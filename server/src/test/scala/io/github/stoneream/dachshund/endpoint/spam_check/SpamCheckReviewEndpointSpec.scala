package io.github.stoneream.dachshund.endpoint.spam_check

import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.endpoint.home.HomeEndpointFixture.*
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserPlaylistSettingDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.{UserPlaylistSettingSource, UserSource}
import io.github.stoneream.dachshund.infra.db.ex.UserDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.transaction.DatabaseRole
import io.github.stoneream.dachshund.infra.db.writer.{ArtistReleasesWriter, SpotifyUserWriter, UserFollowedArtistsWriter, UserNewReleaseEventsWriter, UserPlaylistSettingWriter, UserSessionTokenWriter}
import io.github.stoneream.dachshund.lib.auth.SessionTokenService
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.model.PlaylistUsageType
import io.github.stoneream.dachshund.module.{ApplicationModule, DatabaseInitializer}
import io.github.stoneream.dachshund.service.spotify.auth.access_token.{SpotifyAuthorizationCodeAccessTokenProvider, SpotifyAuthorizationCodeAccessTokenProviderImpl}
import io.github.stoneream.dachshund.service.spotify.client.{SpotifyClient, SpotifyClientImpl}
import io.github.stoneream.dachshund.service.spotify.oauth_client.{SpotifyOAuthClient, SpotifyOAuthClientImpl}
import io.github.stoneream.dachshund.service.spotify.user_profile_client.{SpotifyUserProfileClient, SpotifyUserProfileClientImpl}
import io.github.stoneream.dachshund.test.lib.PlayApplicationDatabaseSupport
import org.mockito.scalatest.IdiomaticMockito
import org.scalatest.OptionValues
import org.scalatest.featurespec.AnyFeatureSpec
import play.api.Application
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.mvc.Cookie
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import scalikejdbc.*

import java.time.LocalDate

class SpamCheckReviewEndpointSpec extends AnyFeatureSpec with PlayApplicationDatabaseSupport with OptionValues with IdiomaticMockito {
  private val dateTimeService = mock[DateTimeService]
  dateTimeService.now() returns fixedNow

  override protected lazy val app: Application = GuiceApplicationBuilder()
    .disable[ApplicationModule]
    .overrides(
      bind[ApplicationConfig].toInstance(testApplicationConfig),
      bind[DateTimeService].toInstance(dateTimeService),
      bind[SpotifyOAuthClient].to[SpotifyOAuthClientImpl],
      bind[SpotifyUserProfileClient].to[SpotifyUserProfileClientImpl],
      bind[SpotifyAuthorizationCodeAccessTokenProvider].to[SpotifyAuthorizationCodeAccessTokenProviderImpl],
      bind[SpotifyClient].to[SpotifyClientImpl],
      bind[DatabaseInitializer].toSelf.eagerly()
    )
    .build()

  private val userWriter = new SpotifyUserWriter
  private val userSessionTokenWriter = new UserSessionTokenWriter
  private val followedArtistWriter = new UserFollowedArtistsWriter
  private val artistReleasesWriter = new ArtistReleasesWriter
  new UserNewReleaseEventsWriter
  private val playlistSettingWriter = new UserPlaylistSettingWriter

  Feature("保留中画面") {
    Scenario("UNKNOWN と判定し、まだ判断していないリリースだけを、短い理由と詳しい理由と操作ボタンつきで表示する") {
      val user = writeLoggedInUserSession()
      val pendingId =
        writePendingRelease(user.userId, JuneReleaseRow.copy(releaseName = "Pending Release"), shortReason = "死去の情報が不確か", detailReason = "名義は過去と一致する")
      writeSpamCheck(user.userId, artistReleaseId = writeRelease(JulyFirstReleaseRow), verdict = "NOT_SPAM")
      writeSpamCheck(user.userId, artistReleaseId = writeRelease(JulySecondReleaseRow), verdict = "UNKNOWN", userDecision = Some("EXCLUDE"))

      val result = route(app, getRequest("/spam-check/pending", user.sessionToken)).value
      val html = contentAsString(result)

      assert(status(result) == OK)
      assert(html.contains("Pending Release"))
      assert(!html.contains(JulyFirstReleaseRow.releaseName))
      assert(!html.contains(JulySecondReleaseRow.releaseName))
      assert(html.contains("<summary>死去の情報が不確か</summary>"))
      assert(html.contains("名義は過去と一致する"))
      assert(html.contains(s"""action="/spam-check/pending/$pendingId/approve""""))
      assert(html.contains(s"""action="/spam-check/pending/$pendingId/exclude""""))
      assert(html.contains("2026年6月"))
    }

    Scenario("トップページに保留中のリリースの件数を表示する") {
      val user = writeLoggedInUserSession()
      writePendingRelease(user.userId, JuneReleaseRow)

      val html = contentAsString(route(app, getRequest("/", user.sessionToken)).value)

      assert(html.contains("""<a href="/spam-check/pending">スパム判定で保留中のリリースが 1 件あります</a>"""))
    }

    Scenario("プレイリストに追加すると、リリース日が 30 日より前でも新着リリースイベントと playlist 通知キューを作成する") {
      val user = writeLoggedInUserSession()
      writePlaylistSetting(user.userId)
      val oldRelease = JuneReleaseRow.copy(releaseDateText = "2026-05-01", releaseDateAt = Some(LocalDate.of(2026, 5, 1).atStartOfDay()))
      val pendingId = writePendingRelease(user.userId, oldRelease)

      val result = route(app, postRequest(s"/spam-check/pending/$pendingId/approve", user.sessionToken)).value

      assert(status(result) == SEE_OTHER)
      assert(redirectLocation(result).value == "/spam-check/pending")
      assert(flash(result).get("success").contains("リリースを playlist に追加します。"))
      assert(eventRows(user.userId) == Seq(("spam-check-pending-approve", s"user:${user.userId}")))
      assert(countNotificationQueues(user.userId) == 1)
      assert(userDecision(pendingId) == Some("ADD_TO_PLAYLIST"))
      assert(!contentAsString(route(app, getRequest("/spam-check/pending", user.sessionToken)).value).contains(oldRelease.releaseName))
    }

    Scenario("除外すると判断を保存し、新着リリースイベントは作成しない") {
      val user = writeLoggedInUserSession()
      val pendingId = writePendingRelease(user.userId, JuneReleaseRow)

      val result = route(app, postRequest(s"/spam-check/pending/$pendingId/exclude", user.sessionToken)).value

      assert(status(result) == SEE_OTHER)
      assert(flash(result).get("success").contains("リリースを除外しました。除外履歴画面で取り消せます。"))
      assert(userDecision(pendingId) == Some("EXCLUDE"))
      assert(eventRows(user.userId).isEmpty)
    }

    Scenario("ほかのユーザーの保留中のリリースや、判断済みのリリースは操作できない") {
      val user = writeLoggedInUserSession()
      val otherUserId = databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userWriter.write(otherUserRow)
      }
      val otherPendingId = writePendingRelease(otherUserId, JuneReleaseRow)
      val decidedId = writeSpamCheck(user.userId, writeRelease(JulyFirstReleaseRow), verdict = "UNKNOWN", userDecision = Some("EXCLUDE"))

      val otherResult = route(app, postRequest(s"/spam-check/pending/$otherPendingId/approve", user.sessionToken)).value
      val decidedResult = route(app, postRequest(s"/spam-check/pending/$decidedId/approve", user.sessionToken)).value

      assert(flash(otherResult).get("error").contains("対象のリリースは保留中ではありません。"))
      assert(flash(decidedResult).get("error").contains("対象のリリースは保留中ではありません。"))
      assert(userDecision(otherPendingId).isEmpty)
      assert(userDecision(decidedId) == Some("EXCLUDE"))
      assert(eventRows(user.userId).isEmpty)
      assert(eventRows(otherUserId).isEmpty)
    }

    Scenario("判定 ID が数値でない場合は 400 を返す") {
      val user = writeLoggedInUserSession()

      val result = route(app, postRequest("/spam-check/pending/abc/approve", user.sessionToken)).value

      assert(status(result) == BAD_REQUEST)
    }

    Scenario("ログインしていない場合は保留中画面を表示しない") {
      val result = route(app, FakeRequest(GET, "/spam-check/pending").withHeaders(HOST -> "localhost:9000")).value

      assert(status(result) == SEE_OTHER)
    }
  }

  Feature("除外履歴画面") {
    Scenario("SPAM と判定したリリースと、保留中画面で除外したリリースを表示し、それ以外は表示しない") {
      val user = writeLoggedInUserSession()
      val spamId = writeSpamCheck(user.userId, writeRelease(JuneReleaseRow.copy(releaseName = "Spam Release")), verdict = "SPAM", shortReason = "名義が過去と異なる")
      val userExcludedId = writeSpamCheck(user.userId, writeRelease(JulyFirstReleaseRow), verdict = "UNKNOWN", userDecision = Some("EXCLUDE"))
      writeSpamCheck(user.userId, writeRelease(JulySecondReleaseRow), verdict = "SPAM", userDecision = Some("ADD_TO_PLAYLIST"))
      val notSpamRelease = JuneReleaseRow.copy(spotifyReleaseCode = "not-spam", releaseName = "Not Spam Release")
      writeSpamCheck(user.userId, writeRelease(notSpamRelease), verdict = "NOT_SPAM")

      val result = route(app, getRequest("/spam-check/excluded", user.sessionToken)).value
      val html = contentAsString(result)

      assert(status(result) == OK)
      assert(html.contains("Spam Release"))
      assert(html.contains(JulyFirstReleaseRow.releaseName))
      assert(!html.contains(JulySecondReleaseRow.releaseName))
      assert(!html.contains("Not Spam Release"))
      assert(html.contains("<summary>名義が過去と異なる</summary>"))
      assert(html.split("保留中画面で除外</span>").length - 1 == 1)
      assert(html.contains(s"""action="/spam-check/excluded/$spamId/restore""""))
      assert(html.contains(s"""action="/spam-check/excluded/$userExcludedId/restore""""))
    }

    Scenario("除外を取り消すと、リリース日が 30 日より前でも新着リリースイベントと playlist 通知キューを作成する") {
      val user = writeLoggedInUserSession()
      writePlaylistSetting(user.userId)
      val oldRelease = JuneReleaseRow.copy(releaseDateText = "2026-05-01", releaseDateAt = Some(LocalDate.of(2026, 5, 1).atStartOfDay()))
      val spamId = writeSpamCheck(user.userId, writeRelease(oldRelease), verdict = "SPAM")
      val userExcludedId = writeSpamCheck(user.userId, writeRelease(JulyFirstReleaseRow), verdict = "UNKNOWN", userDecision = Some("EXCLUDE"))

      val spamResult = route(app, postRequest(s"/spam-check/excluded/$spamId/restore", user.sessionToken)).value
      val userExcludedResult = route(app, postRequest(s"/spam-check/excluded/$userExcludedId/restore", user.sessionToken)).value

      assert(status(spamResult) == SEE_OTHER)
      assert(redirectLocation(spamResult).value == "/spam-check/excluded")
      assert(flash(spamResult).get("success").contains("除外を取り消しました。リリースを playlist に追加します。"))
      assert(flash(userExcludedResult).get("success").contains("除外を取り消しました。リリースを playlist に追加します。"))
      assert(eventRows(user.userId) == Seq.fill(2)(("spam-check-excluded-restore", s"user:${user.userId}")))
      assert(countNotificationQueues(user.userId) == 2)
      assert(userDecision(spamId) == Some("ADD_TO_PLAYLIST"))
      assert(userDecision(userExcludedId) == Some("ADD_TO_PLAYLIST"))
      assert(!contentAsString(route(app, getRequest("/spam-check/excluded", user.sessionToken)).value).contains(oldRelease.releaseName))
    }

    Scenario("ほかのユーザーの除外したリリースや、保留中のリリースは取り消せない") {
      val user = writeLoggedInUserSession()
      val otherUserId = databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userWriter.write(otherUserRow)
      }
      val otherSpamId = writeSpamCheck(otherUserId, writeRelease(JuneReleaseRow), verdict = "SPAM")
      val pendingId = writePendingRelease(user.userId, JulyFirstReleaseRow)

      val otherResult = route(app, postRequest(s"/spam-check/excluded/$otherSpamId/restore", user.sessionToken)).value
      val pendingResult = route(app, postRequest(s"/spam-check/excluded/$pendingId/restore", user.sessionToken)).value

      assert(flash(otherResult).get("error").contains("対象のリリースは除外されていません。"))
      assert(flash(pendingResult).get("error").contains("対象のリリースは除外されていません。"))
      assert(userDecision(otherSpamId).isEmpty)
      assert(userDecision(pendingId).isEmpty)
      assert(eventRows(user.userId).isEmpty)
      assert(eventRows(otherUserId).isEmpty)
    }
  }

  private val otherUserRow = UserSource(
    userName = "other-user",
    displayName = "other user",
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

  private def writeLoggedInUserSession(): LoggedInUser =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      val userId = userWriter.write(UserRow)
      followedArtistWriter.write(followedArtistRow(userId))
      val issuedSessionToken = new SessionTokenService(testApplicationConfig, dateTimeService).issue(userId)
      userSessionTokenWriter.write(userSessionTokenRow(userId, issuedSessionToken))
      LoggedInUser(userId, issuedSessionToken.value)
    }

  private def writeRelease(row: io.github.stoneream.dachshund.infra.db.generated.ArtistReleaseDbRow): Long =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      artistReleasesWriter.write(row)
    }

  private def writePendingRelease(
      userId: Long,
      row: io.github.stoneream.dachshund.infra.db.generated.ArtistReleaseDbRow,
      shortReason: String = "判断できない",
      detailReason: String = "詳しい理由"
  ): Long =
    writeSpamCheck(userId, writeRelease(row), verdict = "UNKNOWN", shortReason = shortReason, detailReason = detailReason)

  private def writeSpamCheck(
      userId: Long,
      artistReleaseId: Long,
      verdict: String,
      userDecision: Option[String] = None,
      shortReason: String = "判断できない",
      detailReason: String = "詳しい理由"
  ): Long =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      sql"""
        insert into user_release_spam_check (
          user_id, artist_release_id, status, verdict, short_reason, detail_reason, model_code, judged_at,
          user_decision, attempt_count, completed_at, created_at, updated_at, created_user, updated_user
        ) values (
          {userId}, {artistReleaseId}, 'SUCCEEDED', {verdict}, {shortReason}, {detailReason}, 'claude-opus-5-6', {now},
          {userDecision}, 1, {now}, {now}, {now}, 'system', 'system'
        )
      """
        .bindByName(
          "userId" -> userId,
          "artistReleaseId" -> artistReleaseId,
          "verdict" -> verdict,
          "shortReason" -> shortReason,
          "detailReason" -> detailReason,
          "userDecision" -> userDecision,
          "now" -> fixedNow.toLocalDateTime
        )
        .updateAndReturnGeneratedKey
        .apply()
    }

  private def writePlaylistSetting(userId: Long): Unit =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      playlistSettingWriter.write(
        UserPlaylistSettingSource(
          userId = userId,
          playlistUsageType = PlaylistUsageType.NewReleaseNotification,
          spotifyPlaylistCode = "playlist-1",
          spotifyPlaylistUri = "spotify:playlist:playlist-1",
          playlistName = "New Releases",
          enabled = 1L,
          createdAt = fixedNow,
          updatedAt = fixedNow,
          deletedAt = None,
          createdUser = AuditUser.System,
          updatedUser = AuditUser.System,
          deletedUser = AuditUser.Empty,
          deleted = 0L,
          lockVersion = 0L
        ).toUserPlaylistSettingDbRow
      )
      ()
    }

  private def getRequest(path: String, sessionToken: String) =
    FakeRequest(GET, path)
      .withHeaders(HOST -> "localhost:9000")
      .withCookies(Cookie(testApplicationConfig.cookie.session.name, sessionToken))

  private def postRequest(path: String, sessionToken: String) =
    FakeRequest(POST, path)
      .withHeaders(HOST -> "localhost:9000")
      .withCookies(Cookie(testApplicationConfig.cookie.session.name, sessionToken))
      .withFormUrlEncodedBody()

  private def eventRows(userId: Long): Seq[(String, String)] =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"select detection_sync_code, created_user from user_new_release_event where user_id = {userId} order by id"
        .bindByName("userId" -> userId)
        .map(rs => rs.string("detection_sync_code") -> rs.string("created_user"))
        .list
        .apply()
    }

  private def countNotificationQueues(userId: Long): Long =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"""
        select count(*) as queue_count
        from user_new_release_notification_delivery_queue q
          inner join user_new_release_event e on e.id = q.user_new_release_event_id
        where e.user_id = {userId}
      """
        .bindByName("userId" -> userId)
        .map(_.long("queue_count"))
        .single
        .apply()
        .getOrElse(0L)
    }

  private def userDecision(spamCheckId: Long): Option[String] =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"select user_decision from user_release_spam_check where id = {id}"
        .bindByName("id" -> spamCheckId)
        .map(_.stringOpt("user_decision"))
        .single
        .apply()
        .flatten
    }

  private final case class LoggedInUser(
      userId: Long,
      sessionToken: String
  )
}
