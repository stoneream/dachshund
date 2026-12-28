package io.github.stoneream.dachshund.daemon.handler.spam_check.user_release_spam_check

import com.google.inject.AbstractModule
import io.github.stoneream.dachshund.daemon.test.DaemonHandlerDatabaseSpecSupport
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.ArtistReleaseCreditDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.ArtistReleaseDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.ReleaseTrackCreditDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.ReleaseTrackDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserFollowedArtistDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.{ArtistReleaseCreditSource, ArtistReleaseSource, ReleaseTrackCreditSource, ReleaseTrackSource, UserFollowedArtistSource, UserSource, UserSpamCheckSettingSource}
import io.github.stoneream.dachshund.infra.db.transaction.DatabaseRole
import io.github.stoneream.dachshund.infra.db.writer.{ArtistReleasesWriter, SpotifyUserWriter, UserFollowedArtistsWriter, UserSpamCheckSettingWriter, UserWebhookSettingWriter}
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.encrypt.anthropic.AnthropicApiKeyEncryptor
import io.github.stoneream.dachshund.lib.encrypt.webhook.WebhookUrlEncryptor
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.{SpamCheckVerdict, WebhookProvider}
import io.github.stoneream.dachshund.service.claude.model.{SpamCheckInput, SpamCheckJudgement}
import io.github.stoneream.dachshund.service.claude.{ClaudeApiClient, ClaudeApiClientException}
import org.scalatest.featurespec.AnyFeatureSpec
import scalikejdbc.*

import java.time.LocalDate
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.duration.*
import scala.concurrent.{ExecutionContext, Future}
import scala.jdk.CollectionConverters.*

class UserReleaseSpamCheckHandlerSpec extends AnyFeatureSpec with DaemonHandlerDatabaseSpecSupport {
  private given LoggingContext = LoggingContext("user-release-spam-check-handler-spec")

  private val fixedNow = BusinessDateTime.from("2026-12-28T12:00:00+09:00")
  private val settingCreatedAt = fixedNow.minus(1.day)
  private val artistCode = "artist-followed"

  private val userWriter = new SpotifyUserWriter
  private val followedArtistWriter = new UserFollowedArtistsWriter
  private val artistReleasesWriter = new ArtistReleasesWriter
  private val settingWriter = new UserSpamCheckSettingWriter
  private lazy val encryptor = new AnthropicApiKeyEncryptor(testApplicationConfig)
  private val webhookSettingWriter = new UserWebhookSettingWriter
  private lazy val webhookUrlEncryptor = new WebhookUrlEncryptor(testApplicationConfig)

  Feature("新着リリースのスパム判定ジョブ") {
    Scenario("API キーを登録した後に保存した新着リリースだけを判定し、結果を保存する") {
      val client = new RecordingClaudeApiClient(_ => Future.successful(judgement(SpamCheckVerdict.Spam)))
      val (userId, newReleaseId, oldReleaseId) = databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUserWithSetting("user-a")
        val oldReleaseId = writeRelease("release-old", createdAt = fixedNow.minus(10.days), releaseDate = LocalDate.of(2026, 12, 20), label = "Old Label")
        val newReleaseId = writeRelease("release-new", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "New Label")
        artistReleasesWriter.writeArtistReleaseCredit(releaseCredit(oldReleaseId, 1, artistCode, "Followed Artist"))
        artistReleasesWriter.writeArtistReleaseCredit(releaseCredit(newReleaseId, 1, artistCode, "Followed Artist"))
        artistReleasesWriter.writeArtistReleaseCredit(releaseCredit(newReleaseId, 2, "artist-unknown", "Unknown Producer"))
        val trackId = artistReleasesWriter.writeReleaseTrack(track(newReleaseId, "track-new-1", "New Track"))
        artistReleasesWriter.writeReleaseTrackCredit(trackCredit(trackId, "artist-unknown", "Unknown Producer"))
        (userId, newReleaseId, oldReleaseId)
      }

      unsafeRun(createHandler(client).handle())

      assert(checkRows() == Seq(CheckRow(userId, newReleaseId, "SUCCEEDED", Some("SPAM"), "名義が過去と異なる", "claude-opus-5-6", Some(1200), Some(300), 1, "")))
      val calls = client.calls.asScala.toSeq
      assert(calls.map(call => (call.apiKey, call.modelCode)) == Seq(("sk-ant-user-a", "claude-opus-5-6")))
      val input = calls.head.input
      assert(input.followedArtistName == "Followed Artist")
      assert(input.release.name == "release-new")
      assert(input.release.labelName.contains("New Label"))
      assert(input.release.credits == Seq("Followed Artist", "Unknown Producer"))
      assert(input.tracks == Seq(SpamCheckInput.Track(1, 1, "New Track", Seq("Unknown Producer"))))
      assert(
        input.pastReleases.map(release => (release.name, release.labelName, release.credits)) == Seq(("release-old", Some("Old Label"), Seq("Followed Artist")))
      )
      assert(!checkRows().exists(_.artistReleaseId == oldReleaseId))
    }

    Scenario("API キーが無効な場合は、そのユーザーの残りの対象も判定せずに止める") {
      val client = new RecordingClaudeApiClient(_ => Future.failed(ClaudeApiClientException.InvalidApiKey))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writeUserWithSetting("user-c")
        writeRelease("release-c-1", createdAt = fixedNow.minus(2.hours), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
        writeRelease("release-c-2", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }

      unsafeRun(createHandler(client).handle())

      assert(client.calls.size == 1)
      assert(checkRows().map(row => (row.status, row.lastErrorType)) == Seq(("BLOCKED", "invalid_api_key"), ("BLOCKED", "invalid_api_key")))
    }

    Scenario("一時的な失敗は後で再試行し、試行回数の上限に達したら判定せずに終える") {
      val client = new RecordingClaudeApiClient(_ => Future.failed(ClaudeApiClientException.Unavailable(new RuntimeException("down"))))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writeUserWithSetting("user-d")
        writeRelease("release-d", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }

      unsafeRun(createHandler(client).handle())

      assert(checkRows().map(row => (row.status, row.attemptCount, row.lastErrorType)) == Seq(("SCHEDULED", 1, "network")))
      assert(nextAttemptAts() == Seq(Some(fixedNow.plus(1.minute).toLocalDateTime)))

      setScheduledAttempt(attemptCount = 2, nextAttemptAt = fixedNow)
      unsafeRun(createHandler(client).handle())

      assert(checkRows().map(row => (row.status, row.attemptCount, row.lastErrorType)) == Seq(("SKIPPED", 3, "network")))
    }

    Scenario("判定を拒否された対象は再試行せずに終える") {
      val client = new RecordingClaudeApiClient(_ => Future.failed(ClaudeApiClientException.Refused))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writeUserWithSetting("user-e")
        writeRelease("release-e", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }

      unsafeRun(createHandler(client).handle())

      assert(checkRows().map(row => (row.status, row.verdict, row.lastErrorType)) == Seq(("SKIPPED", None, "refused")))
    }

    Scenario("API キーを登録していないユーザーの新着リリースは判定しない") {
      val client = new RecordingClaudeApiClient(_ => Future.successful(judgement(SpamCheckVerdict.NotSpam)))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = userWriter.write(userRow("user-f"))
        followedArtistWriter.write(followedArtistRow(userId))
        writeRelease("release-f", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }

      unsafeRun(createHandler(client).handle())

      assert(client.calls.isEmpty)
      assert(checkRows().isEmpty)
    }
  }

  Feature("webhook の通知キュー") {
    Scenario("UNKNOWN と判定したリリースを、webhook を登録したユーザーにだけまとめて積む") {
      val client = new RecordingClaudeApiClient(input =>
        Future.successful(if (input.release.name.startsWith("release-n")) judgement(SpamCheckVerdict.NotSpam) else judgement(SpamCheckVerdict.Unknown))
      )
      val withWebhook = databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUserWithSetting("user-w")
        writeWebhook(userId)
        writeUserWithSetting("user-x")
        writeRelease("release-u-1", createdAt = fixedNow.minus(2.hours), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
        writeRelease("release-u-2", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
        writeRelease("release-n-1", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
        userId
      }

      unsafeRun(createHandler(client).handle())

      val rows = queueRows()
      assert(rows.map(row => (row.userId, row.notificationType, row.dedupeKey)) == Seq((withWebhook, "SPAM_CHECK_PENDING", None)))
      assert(
        rows.head.messageText ==
          """スパム判定で、スパムかどうかを判断できなかったリリースが 2 件あります。playlist には追加していません。
            |保留中画面: https://dachshund.example.com/spam-check/pending
            |
            |Followed Artist / release-u-1
            |理由: 名義が過去と異なる
            |https://open.spotify.com/album/release-u-1
            |
            |Followed Artist / release-u-2
            |理由: 名義が過去と異なる
            |https://open.spotify.com/album/release-u-2""".stripMargin
      )
    }

    Scenario("API キーの認証エラーは、キーを登録し直すまで 1 回だけ積む") {
      val client = new RecordingClaudeApiClient(_ => Future.failed(ClaudeApiClientException.InvalidApiKey))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writeWebhook(writeUserWithSetting("user-k"))
        writeRelease("release-k-1", createdAt = fixedNow.minus(2.hours), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }

      unsafeRun(createHandler(client).handle())
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writeRelease("release-k-2", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }
      unsafeRun(createHandler(client).handle())

      assert(client.calls.size == 2)
      val rows = queueRows()
      assert(rows.map(_.notificationType) == Seq("SPAM_CHECK_INVALID_API_KEY"))
      assert(rows.head.dedupeKey.exists(_.startsWith("spam-check-invalid-api-key:")))
      assert(rows.head.messageText.contains("設定画面: https://dachshund.example.com/user-settings"))
    }

    Scenario("再試行の上限に達して判定せずに終えたリリースは、件数と原因を積む") {
      val client = new RecordingClaudeApiClient(_ => Future.failed(ClaudeApiClientException.Unavailable(new RuntimeException("down"))))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writeWebhook(writeUserWithSetting("user-g"))
        writeRelease("release-g", createdAt = fixedNow.minus(1.hour), releaseDate = LocalDate.of(2026, 12, 27), label = "Label")
      }

      unsafeRun(createHandler(client).handle())
      assert(queueRows().isEmpty)

      setScheduledAttempt(attemptCount = 2, nextAttemptAt = fixedNow)
      unsafeRun(createHandler(client).handle())

      assert(
        queueRows().map(row => (row.notificationType, row.messageText)) == Seq(
          ("SPAM_CHECK_GAVE_UP", "スパム判定に失敗し続けたため、1 件のリリースを判定せずに新着リリースとして通知しました。\n原因: 接続の失敗 1 件")
        )
      )
    }
  }

  private final case class Call(apiKey: String, modelCode: String, input: SpamCheckInput)

  private final class RecordingClaudeApiClient(respond: SpamCheckInput => Future[SpamCheckJudgement])
      extends ClaudeApiClient(testApplicationConfig, directIoDispatcher) {
    val calls = new ConcurrentLinkedQueue[Call]()

    override def judgeSpam(apiKey: String, modelCode: String, input: SpamCheckInput)(using LoggingContext): Future[SpamCheckJudgement] = {
      calls.add(Call(apiKey, modelCode, input))
      respond(input)
    }
  }

  private object directIoDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = runnable.run()
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }

  private def createHandler(client: ClaudeApiClient): UserReleaseSpamCheckHandler = {
    val module = new AbstractModule {
      override def configure(): Unit =
        bind(classOf[ClaudeApiClient]).toInstance(client)
    }
    createInjector(fixedNow, module).getInstance(classOf[UserReleaseSpamCheckHandler])
  }

  private def judgement(verdict: SpamCheckVerdict): SpamCheckJudgement =
    SpamCheckJudgement(
      verdict = verdict,
      shortReason = "名義が過去と異なる",
      detailReason = "過去のリリースにない名義が含まれる",
      modelCode = "claude-opus-5-6",
      inputTokens = 1200,
      outputTokens = 300
    )

  private def writeUserWithSetting(userName: String)(using DBSession): Long = {
    val userId = userWriter.write(userRow(userName))
    followedArtistWriter.write(followedArtistRow(userId))
    val encrypted = encryptor.encrypt(s"sk-ant-$userName", AnthropicApiKeyEncryptor.aad(userId, encryptor.keyVersion))
    settingWriter.upsert(
      UserSpamCheckSettingSource(
        userId = userId,
        anthropicApiKeyCipher = encrypted.cipherText,
        anthropicApiKeyNonce = encrypted.nonce,
        anthropicApiKeyTag = encrypted.tag,
        encryptionAlgorithm = encrypted.algorithm,
        encryptionKeyVersion = encrypted.keyVersion,
        modelCode = "claude-opus-5-6",
        createdAt = settingCreatedAt,
        updatedAt = settingCreatedAt,
        deletedAt = None,
        createdUser = AuditUser.User(userId),
        updatedUser = AuditUser.User(userId),
        deletedUser = AuditUser.Empty,
        deleted = 0L,
        lockVersion = 0L
      ).toUserSpamCheckSettingDbRow
    )
    userId
  }

  private def writeWebhook(userId: Long)(using DBSession): Unit = {
    val url = s"https://discord.com/api/webhooks/$userId/token"
    webhookSettingWriter.upsert(
      userId,
      WebhookProvider.Discord,
      webhookUrlEncryptor.encrypt(url, WebhookUrlEncryptor.aad(userId, webhookUrlEncryptor.keyVersion)),
      settingCreatedAt
    )
    ()
  }

  private def writeRelease(name: String, createdAt: BusinessDateTime, releaseDate: LocalDate, label: String)(using DBSession): Long =
    artistReleasesWriter.write(
      ArtistReleaseSource(
        spotifyReleaseCode = name,
        sourceSpotifyArtistCode = artistCode,
        releaseName = name,
        releaseType = "SINGLE",
        albumType = "single",
        albumGroup = None,
        spotifyReleaseUri = s"spotify:album:$name",
        spotifyUrl = s"https://open.spotify.com/album/$name",
        href = s"https://api.spotify.com/v1/albums/$name",
        primaryImageUrl = "",
        primaryImageHeight = None,
        primaryImageWidth = None,
        imagesJson = None,
        releaseDateText = releaseDate.toString,
        releaseDatePrecision = "day",
        releaseDateAt = Some(releaseDate.atStartOfDay()),
        totalTracksCount = Some(1),
        labelName = Some(label),
        normalizedLabelName = Some(label.toLowerCase),
        externalIdsJson = None,
        upcCode = None,
        eanCode = None,
        isrcCode = None,
        copyrightsJson = None,
        availableMarketsJson = None,
        genresJson = None,
        restrictionsJson = None,
        popularity = None,
        syncedAt = Some(createdAt),
        createdAt = createdAt,
        updatedAt = createdAt,
        deletedAt = None,
        createdUser = AuditUser.System,
        updatedUser = AuditUser.System,
        deletedUser = AuditUser.Empty,
        deleted = 0L,
        lockVersion = 0L
      ).toArtistReleaseDbRow
    )

  private def releaseCredit(artistReleaseId: Long, order: Int, code: String, name: String) =
    ArtistReleaseCreditSource(
      artistReleaseId = artistReleaseId,
      creditOrder = order,
      spotifyArtistCode = code,
      artistName = name,
      createdAt = fixedNow,
      updatedAt = fixedNow,
      deletedAt = None,
      createdUser = AuditUser.System,
      updatedUser = AuditUser.System,
      deletedUser = AuditUser.Empty,
      deleted = 0L,
      lockVersion = 0L
    ).toArtistReleaseCreditDbRow

  private def track(artistReleaseId: Long, code: String, name: String) =
    ReleaseTrackSource(
      artistReleaseId = artistReleaseId,
      spotifyTrackCode = code,
      trackName = name,
      spotifyTrackUri = s"spotify:track:$code",
      spotifyUrl = s"https://open.spotify.com/track/$code",
      href = s"https://api.spotify.com/v1/tracks/$code",
      discNumber = 1,
      trackNumber = 1,
      durationMs = Some(180000),
      explicit = Some(0L),
      isPlayable = Some(1L),
      isLocal = None,
      linkedFromSpotifyTrackCode = None,
      linkedFromSpotifyTrackUri = None,
      previewUrl = None,
      externalIdsJson = None,
      isrcCode = None,
      eanCode = None,
      upcCode = None,
      availableMarketsJson = None,
      restrictionsJson = None,
      popularity = None,
      syncedAt = Some(fixedNow),
      createdAt = fixedNow,
      updatedAt = fixedNow,
      deletedAt = None,
      createdUser = AuditUser.System,
      updatedUser = AuditUser.System,
      deletedUser = AuditUser.Empty,
      deleted = 0L,
      lockVersion = 0L
    ).toReleaseTrackDbRow

  private def trackCredit(releaseTrackId: Long, code: String, name: String) =
    ReleaseTrackCreditSource(
      releaseTrackId = releaseTrackId,
      creditOrder = 1,
      spotifyArtistCode = code,
      artistName = name,
      createdAt = fixedNow,
      updatedAt = fixedNow,
      deletedAt = None,
      createdUser = AuditUser.System,
      updatedUser = AuditUser.System,
      deletedUser = AuditUser.Empty,
      deleted = 0L,
      lockVersion = 0L
    ).toReleaseTrackCreditDbRow

  private def userRow(userName: String) =
    UserSource(
      userName = userName,
      displayName = userName,
      timeZone = "Asia/Tokyo",
      enabled = 1L,
      createdAt = fixedNow,
      updatedAt = fixedNow,
      deletedAt = None,
      createdUser = AuditUser.System,
      updatedUser = AuditUser.System,
      deletedUser = AuditUser.Empty,
      deleted = 0L,
      lockVersion = 0L
    ).toUserDbRow

  private def followedArtistRow(userId: Long) =
    UserFollowedArtistSource(
      userId = userId,
      spotifyArtistCode = artistCode,
      artistName = "Followed Artist",
      spotifyArtistUri = s"spotify:artist:$artistCode",
      spotifyUrl = s"https://open.spotify.com/artist/$artistCode",
      href = s"https://api.spotify.com/v1/artists/$artistCode",
      primaryImageUrl = "",
      primaryImageHeight = None,
      primaryImageWidth = None,
      imagesJson = None,
      genresJson = None,
      followersTotal = None,
      popularity = None,
      firstFollowedAt = Some(settingCreatedAt.minus(30.days)),
      lastSeenAt = Some(fixedNow),
      lastSyncedAt = Some(fixedNow),
      createdAt = fixedNow,
      updatedAt = fixedNow,
      deletedAt = None,
      createdUser = AuditUser.System,
      updatedUser = AuditUser.System,
      deletedUser = AuditUser.Empty,
      deleted = 0L,
      lockVersion = 0L
    ).toUserFollowedArtistDbRow

  private def setScheduledAttempt(attemptCount: Int, nextAttemptAt: BusinessDateTime): Unit =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      sql"update user_release_spam_check set attempt_count = {attemptCount}, next_attempt_at = {nextAttemptAt}"
        .bindByName("attemptCount" -> attemptCount, "nextAttemptAt" -> nextAttemptAt.toLocalDateTime)
        .update
        .apply()
    }

  private final case class CheckRow(
      userId: Long,
      artistReleaseId: Long,
      status: String,
      verdict: Option[String],
      shortReason: String,
      modelCode: String,
      inputTokens: Option[Int],
      outputTokens: Option[Int],
      attemptCount: Int,
      lastErrorType: String
  )

  private def checkRows(): Seq[CheckRow] =
    databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
      sql"""
        select user_id, artist_release_id, status, verdict, short_reason, model_code, input_tokens, output_tokens, attempt_count, last_error_type
        from user_release_spam_check
        order by id asc
      """
        .map { rs =>
          CheckRow(
            userId = rs.long("user_id"),
            artistReleaseId = rs.long("artist_release_id"),
            status = rs.string("status"),
            verdict = rs.stringOpt("verdict"),
            shortReason = rs.string("short_reason"),
            modelCode = rs.string("model_code"),
            inputTokens = rs.intOpt("input_tokens"),
            outputTokens = rs.intOpt("output_tokens"),
            attemptCount = rs.int("attempt_count"),
            lastErrorType = rs.string("last_error_type")
          )
        }
        .list
        .apply()
    }

  private final case class QueueRow(userId: Long, notificationType: String, messageText: String, dedupeKey: Option[String])

  private def queueRows(): Seq[QueueRow] =
    databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
      sql"select user_id, notification_type, message_text, dedupe_key from user_webhook_notification_queue order by id asc"
        .map(rs => QueueRow(rs.long("user_id"), rs.string("notification_type"), rs.string("message_text"), rs.stringOpt("dedupe_key")))
        .list
        .apply()
    }

  private def nextAttemptAts(): Seq[Option[java.time.LocalDateTime]] =
    databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
      sql"select next_attempt_at from user_release_spam_check order by id asc".map(_.localDateTimeOpt("next_attempt_at")).list.apply()
    }
}
