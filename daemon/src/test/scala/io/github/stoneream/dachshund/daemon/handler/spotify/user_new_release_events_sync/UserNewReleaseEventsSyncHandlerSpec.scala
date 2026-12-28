package io.github.stoneream.dachshund.daemon.handler.spotify.user_new_release_events_sync

import io.github.stoneream.dachshund.daemon.test.DaemonHandlerDatabaseSpecSupport
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.ArtistReleaseDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserFollowedArtistDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserPlaylistSettingDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.{ArtistReleaseSource, UserFollowedArtistSource, UserPlaylistSettingSource, UserSource}
import io.github.stoneream.dachshund.infra.db.generated.{UserFollowedArtistDbRow, UserPlaylistSettingDbRow}
import io.github.stoneream.dachshund.infra.db.transaction.DatabaseRole
import io.github.stoneream.dachshund.infra.db.writer.{ArtistReleasesWriter, SpotifyUserWriter, UserFollowedArtistsWriter, UserPlaylistSettingWriter}
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.{PlaylistUsageType, QueueJobStatus, ReleaseNotificationType}
import org.scalatest.featurespec.AnyFeatureSpec
import scalikejdbc.*

import java.time.LocalDate
import scala.concurrent.duration.*

class UserNewReleaseEventsSyncHandlerSpec extends AnyFeatureSpec with DaemonHandlerDatabaseSpecSupport {
  private given LoggingContext = LoggingContext("user-new-release-events-sync-handler-spec")

  private val userWriter = new SpotifyUserWriter
  private val followedArtistWriter = new UserFollowedArtistsWriter
  private val artistReleasesWriter = new ArtistReleasesWriter
  private val playlistSettingWriter = new UserPlaylistSettingWriter

  Feature("User new release events sync job handler") {
    Scenario("playlist 設定がある場合はユーザー別新着リリース履歴と通知 queue を作成する") {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = userWriter.write(Rows.UserRow)
        followedArtistWriter.write(Rows.followedArtistRow(userId))
        artistReleasesWriter.write(Rows.ArtistReleaseRow)
        playlistSettingWriter.write(Rows.playlistSettingRow(userId))
      }
      val injector = createInjector(fixedNow)
      val handler = injector.getInstance(classOf[UserNewReleaseEventsSyncHandler])

      unsafeRun(handler.handle())

      assert(
        newReleaseEventRows() == Seq(
          UserNewReleaseEventRow(
            userName = "active-user",
            spotifyReleaseCode = "release-1",
            sourceSpotifyArtistCode = "artist-1",
            detectedAt = fixedNow,
            detectionSyncCode = "user-new-release-events-sync",
            deleted = 0L,
            lockVersion = 0L
          )
        )
      )
      assert(
        notificationQueueRows() == Seq(
          NotificationQueueRow(
            userName = "active-user",
            spotifyReleaseCode = "release-1",
            releaseNotificationType = ReleaseNotificationType.Playlist.dbValue,
            playlistUsageType = PlaylistUsageType.NewReleaseNotification.dbValue,
            status = QueueJobStatus.Scheduled.dbValue,
            nextAttemptAt = fixedNow,
            attemptCount = 0,
            lastAttemptedAt = None,
            lockToken = "",
            deleted = 0L,
            lockVersion = 0L
          )
        )
      )
    }

    Scenario("playlist 設定がない場合はユーザー別新着リリース履歴だけを作成する") {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = userWriter.write(Rows.UserRow)
        followedArtistWriter.write(Rows.followedArtistRow(userId))
        artistReleasesWriter.write(Rows.ArtistReleaseRow)
      }
      val injector = createInjector(fixedNow)
      val handler = injector.getInstance(classOf[UserNewReleaseEventsSyncHandler])

      unsafeRun(handler.handle())

      assert(newReleaseEventRows().size == 1)
      assert(notificationQueueRows().isEmpty)
    }

    Scenario("playlist 設定が無効な場合はユーザー別新着リリース履歴だけを作成する") {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = userWriter.write(Rows.UserRow)
        followedArtistWriter.write(Rows.followedArtistRow(userId))
        artistReleasesWriter.write(Rows.ArtistReleaseRow)
        playlistSettingWriter.write(Rows.playlistSettingRow(userId, enabled = 0L))
      }
      val injector = createInjector(fixedNow)
      val handler = injector.getInstance(classOf[UserNewReleaseEventsSyncHandler])

      unsafeRun(handler.handle())

      assert(newReleaseEventRows().size == 1)
      assert(notificationQueueRows().isEmpty)
    }
  }

  Feature("スパム判定が有効なユーザーの新着リリース") {
    Scenario("判定が終わっていないリリースは、判定を待ってイベントを作成しない") {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUserWithSpamCheck(settingCreatedAt = fixedNow.minus(1.day))
        val queuedReleaseId = artistReleasesWriter.write(releaseRow("release-queued", createdAt = fixedNow.minus(1.hour)))
        artistReleasesWriter.write(releaseRow("release-not-queued", createdAt = fixedNow.minus(1.hour)))
        insertSpamCheck(userId, queuedReleaseId, QueueJobStatus.Scheduled.dbValue, verdict = None)
      }

      runUntilNoTargets()

      assert(newReleaseEventRows().isEmpty)
    }

    Scenario("UNKNOWN と判定したリリースは保留し、SPAM と判定したリリースは除外し、NOT_SPAM と判定なしはイベントを作成する") {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUserWithSpamCheck(settingCreatedAt = fixedNow.minus(1.day))
        Seq(
          ("release-unknown", QueueJobStatus.Succeeded.dbValue, Some("UNKNOWN")),
          ("release-not-spam", QueueJobStatus.Succeeded.dbValue, Some("NOT_SPAM")),
          ("release-spam", QueueJobStatus.Succeeded.dbValue, Some("SPAM")),
          ("release-skipped", QueueJobStatus.Skipped.dbValue, None)
        ).foreach { case (code, status, verdict) =>
          val releaseId = artistReleasesWriter.write(releaseRow(code, createdAt = fixedNow.minus(1.hour)))
          insertSpamCheck(userId, releaseId, status, verdict)
        }
      }

      runUntilNoTargets()

      assert(newReleaseEventRows().map(_.spotifyReleaseCode).toSet == Set("release-not-spam", "release-skipped"))
    }

    Scenario("24 時間を超えて判定を待ったリリースと、API キーの登録前に保存したリリースは、判定なしでイベントを作成する") {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUserWithSpamCheck(settingCreatedAt = fixedNow.minus(3.days))
        val waitedReleaseId = artistReleasesWriter.write(releaseRow("release-waited", createdAt = fixedNow.minus(25.hours)))
        insertSpamCheck(userId, waitedReleaseId, QueueJobStatus.Scheduled.dbValue, verdict = None)
        artistReleasesWriter.write(releaseRow("release-before-setting", createdAt = fixedNow.minus(4.days)))
      }

      runUntilNoTargets()

      assert(newReleaseEventRows().map(_.spotifyReleaseCode).toSet == Set("release-waited", "release-before-setting"))
    }
  }

  // テスト用のジョブ設定は 1 回に 1 件しか作成しないため、作成対象がなくなるまで繰り返す
  private def runUntilNoTargets(): Unit = {
    val handler = createInjector(fixedNow).getInstance(classOf[UserNewReleaseEventsSyncHandler])
    (1 to 10).foreach(_ => unsafeRun(handler.handle()))
  }

  private def writeUserWithSpamCheck(settingCreatedAt: BusinessDateTime)(using DBSession): Long = {
    val userId = userWriter.write(Rows.UserRow)
    followedArtistWriter.write(Rows.followedArtistRow(userId))
    sql"""
      insert into user_spam_check_setting (
        user_id, anthropic_api_key_cipher, anthropic_api_key_nonce, anthropic_api_key_tag,
        encryption_algorithm, encryption_key_version, model_code, created_at, updated_at, created_user, updated_user
      ) values (
        {userId}, x'00', x'00', x'00', 'AES/GCM/NoPadding', 'v1', 'claude-opus-5-6', {createdAt}, {createdAt}, 'system', 'system'
      )
    """.bindByName("userId" -> userId, "createdAt" -> settingCreatedAt.toLocalDateTime).update.apply()
    userId
  }

  private def releaseRow(code: String, createdAt: BusinessDateTime) =
    Rows.ArtistReleaseRow.copy(spotifyReleaseCode = code, createdAt = createdAt.toLocalDateTime, updatedAt = createdAt.toLocalDateTime)

  private def insertSpamCheck(userId: Long, artistReleaseId: Long, status: String, verdict: Option[String])(using DBSession): Unit =
    sql"""
      insert into user_release_spam_check (
        user_id, artist_release_id, status, verdict, next_attempt_at, created_at, updated_at, created_user, updated_user
      ) values (
        {userId}, {artistReleaseId}, {status}, {verdict}, {now}, {now}, {now}, 'system', 'system'
      )
    """
      .bindByName(
        "userId" -> userId,
        "artistReleaseId" -> artistReleaseId,
        "status" -> status,
        "verdict" -> verdict,
        "now" -> fixedNow.toLocalDateTime
      )
      .update
      .apply()

  private final case class UserNewReleaseEventRow(
      userName: String,
      spotifyReleaseCode: String,
      sourceSpotifyArtistCode: String,
      detectedAt: BusinessDateTime,
      detectionSyncCode: String,
      deleted: Long,
      lockVersion: Long
  )

  private final case class NotificationQueueRow(
      userName: String,
      spotifyReleaseCode: String,
      releaseNotificationType: String,
      playlistUsageType: String,
      status: String,
      nextAttemptAt: BusinessDateTime,
      attemptCount: Int,
      lastAttemptedAt: Option[BusinessDateTime],
      lockToken: String,
      deleted: Long,
      lockVersion: Long
  )

  private def newReleaseEventRows(): Seq[UserNewReleaseEventRow] =
    databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
      sql"""
        select
          u.user_name,
          ar.spotify_release_code,
          ar.source_spotify_artist_code,
          unre.detected_at,
          unre.detection_sync_code,
          unre.deleted,
          unre.lock_version
        from user_new_release_event unre
          inner join user u on u.id = unre.user_id
          inner join artist_release ar on ar.id = unre.artist_release_id
        order by unre.id asc
      """
        .map { rs =>
          UserNewReleaseEventRow(
            userName = rs.string("user_name"),
            spotifyReleaseCode = rs.string("spotify_release_code"),
            sourceSpotifyArtistCode = rs.string("source_spotify_artist_code"),
            detectedAt = BusinessDateTime.fromLocalDateTime(rs.localDateTime("detected_at")),
            detectionSyncCode = rs.string("detection_sync_code"),
            deleted = rs.long("deleted"),
            lockVersion = rs.long("lock_version")
          )
        }
        .list
        .apply()
    }

  private def notificationQueueRows(): Seq[NotificationQueueRow] =
    databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
      sql"""
        select
          u.user_name,
          ar.spotify_release_code,
          q.release_notification_type,
          ups.playlist_usage_type,
          q.status,
          q.next_attempt_at,
          q.attempt_count,
          q.last_attempted_at,
          q.lock_token,
          q.deleted,
          q.lock_version
        from user_new_release_notification_delivery_queue q
          inner join user_new_release_event unre on unre.id = q.user_new_release_event_id
          inner join user u on u.id = unre.user_id
          inner join artist_release ar on ar.id = unre.artist_release_id
          inner join user_playlist_setting ups on ups.id = q.playlist_setting_id
        order by q.id asc
      """
        .map { rs =>
          NotificationQueueRow(
            userName = rs.string("user_name"),
            spotifyReleaseCode = rs.string("spotify_release_code"),
            releaseNotificationType = rs.string("release_notification_type"),
            playlistUsageType = rs.string("playlist_usage_type"),
            status = rs.string("status"),
            nextAttemptAt = BusinessDateTime.fromLocalDateTime(rs.localDateTime("next_attempt_at")),
            attemptCount = rs.int("attempt_count"),
            lastAttemptedAt = rs.localDateTimeOpt("last_attempted_at").map(BusinessDateTime.fromLocalDateTime),
            lockToken = rs.string("lock_token"),
            deleted = rs.long("deleted"),
            lockVersion = rs.long("lock_version")
          )
        }
        .list
        .apply()
    }

  private val fixedNow: BusinessDateTime =
    BusinessDateTime.from("2026-06-21T12:00:00+09:00")

  private object Rows {
    val UserRow = UserSource(
      userName = "active-user",
      displayName = "Active User",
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

    def followedArtistRow(userId: Long): UserFollowedArtistDbRow = UserFollowedArtistSource(
      userId = userId,
      spotifyArtistCode = "artist-1",
      artistName = "Artist 1",
      spotifyArtistUri = "",
      spotifyUrl = "",
      href = "",
      primaryImageUrl = "",
      primaryImageHeight = None,
      primaryImageWidth = None,
      imagesJson = None,
      genresJson = None,
      followersTotal = None,
      popularity = None,
      firstFollowedAt = Some(fixedNow),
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

    def playlistSettingRow(
        userId: Long,
        enabled: Long = 1L
    ): UserPlaylistSettingDbRow = UserPlaylistSettingSource(
      userId = userId,
      playlistUsageType = PlaylistUsageType.NewReleaseNotification,
      spotifyPlaylistCode = "playlist-1",
      spotifyPlaylistUri = "spotify:playlist:playlist-1",
      playlistName = "New Releases",
      enabled = enabled,
      createdAt = fixedNow,
      updatedAt = fixedNow,
      deletedAt = None,
      createdUser = AuditUser.System,
      updatedUser = AuditUser.System,
      deletedUser = AuditUser.Empty,
      deleted = 0L,
      lockVersion = 0L
    ).toUserPlaylistSettingDbRow

    val ArtistReleaseRow = ArtistReleaseSource(
      spotifyReleaseCode = "release-1",
      sourceSpotifyArtistCode = "artist-1",
      releaseName = "Release 1",
      releaseType = "ALBUM",
      albumType = "album",
      albumGroup = Some("album"),
      spotifyReleaseUri = "",
      spotifyUrl = "",
      href = "",
      primaryImageUrl = "",
      primaryImageHeight = None,
      primaryImageWidth = None,
      imagesJson = None,
      releaseDateText = "2026-06-20",
      releaseDatePrecision = "day",
      releaseDateAt = Some(LocalDate.of(2026, 6, 20).atStartOfDay()),
      totalTracksCount = None,
      labelName = Some("Label 1"),
      normalizedLabelName = Some("label 1"),
      externalIdsJson = None,
      upcCode = None,
      eanCode = None,
      isrcCode = None,
      copyrightsJson = None,
      availableMarketsJson = None,
      genresJson = None,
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
    ).toArtistReleaseDbRow
  }
}
