package io.github.stoneream.dachshund.endpoint.user_settings

import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.endpoint.home.HomeEndpointFixture.*
import io.github.stoneream.dachshund.infra.db.transaction.DatabaseRole
import io.github.stoneream.dachshund.infra.db.writer.{SpotifyUserWriter, UserSessionTokenWriter, UserWebhookSettingWriter}
import io.github.stoneream.dachshund.lib.auth.SessionTokenService
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.lib.encrypt.webhook.{EncryptedWebhookUrl, WebhookUrlEncryptor}
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.WebhookProvider
import io.github.stoneream.dachshund.module.{ApplicationModule, DatabaseInitializer}
import io.github.stoneream.dachshund.service.spotify.auth.access_token.{SpotifyAuthorizationCodeAccessTokenProvider, SpotifyAuthorizationCodeAccessTokenProviderImpl}
import io.github.stoneream.dachshund.service.spotify.client.{SpotifyClient, SpotifyClientImpl}
import io.github.stoneream.dachshund.service.spotify.oauth_client.{SpotifyOAuthClient, SpotifyOAuthClientImpl}
import io.github.stoneream.dachshund.service.spotify.user_profile_client.{SpotifyUserProfileClient, SpotifyUserProfileClientImpl}
import io.github.stoneream.dachshund.service.webhook.{WebhookClient, WebhookClientException}
import io.github.stoneream.dachshund.test.lib.PlayApplicationDatabaseSupport
import io.github.stoneream.dachshund.usecase.user_settings.webhook_apply.WebhookSettingApplyUseCase
import org.mockito.Mockito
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

import scala.concurrent.Future

class WebhookSettingEndpointSpec extends AnyFeatureSpec with PlayApplicationDatabaseSupport with OptionValues with IdiomaticMockito {
  private val dateTimeService = mock[DateTimeService]
  dateTimeService.now() returns fixedNow

  private val webhookClient = mock[WebhookClient]
  private val encryptor = new WebhookUrlEncryptor(testApplicationConfig)

  override protected lazy val app: Application = GuiceApplicationBuilder()
    .disable[ApplicationModule]
    .overrides(
      bind[ApplicationConfig].toInstance(testApplicationConfig),
      bind[DateTimeService].toInstance(dateTimeService),
      bind[WebhookClient].toInstance(webhookClient),
      bind[SpotifyOAuthClient].to[SpotifyOAuthClientImpl],
      bind[SpotifyUserProfileClient].to[SpotifyUserProfileClientImpl],
      bind[SpotifyAuthorizationCodeAccessTokenProvider].to[SpotifyAuthorizationCodeAccessTokenProviderImpl],
      bind[SpotifyClient].to[SpotifyClientImpl],
      bind[DatabaseInitializer].toSelf.eagerly()
    )
    .build()

  private val userWriter = new SpotifyUserWriter
  private val userSessionTokenWriter = new UserSessionTokenWriter
  private val webhookSettingWriter = new UserWebhookSettingWriter

  private val discordUrl = "https://discord.com/api/webhooks/123/secret-token"

  Feature("webhook の設定") {
    Scenario("未登録の場合は URL の入力欄だけを表示し、削除ボタンを表示しない") {
      Mockito.reset(webhookClient)
      val loggedInUser = writeLoggedInUserSession()

      val html = contentAsString(route(app, getSettingsRequest(loggedInUser.sessionToken)).value)

      assert(html.contains("""<form class="settings-form" method="post" action="/user-settings/webhook">"""))
      assert(html.contains("""placeholder="https://discord.com/api/webhooks/...""""))
      assert(!html.contains("登録済み（Discord）"))
      assert(!html.contains("/user-settings/webhook/delete"))
    }

    Scenario("テストメッセージを送れた場合だけ、URL を暗号化して保存する") {
      Mockito.reset(webhookClient)
      webhookClient.send(WebhookProvider.Discord, discordUrl, WebhookSettingApplyUseCase.TestMessage)(using *[LoggingContext]) returns Future.unit
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postRequest("/user-settings/webhook", loggedInUser.sessionToken, "webhookUrl" -> s" $discordUrl ")).value

      assert(status(result) == SEE_OTHER)
      assert(redirectLocation(result).value == "/user-settings")
      assert(flash(result).get("success").contains("Discord の webhook を登録し、テストメッセージを送信しました。"))
      val stored = findWebhookSetting(loggedInUser.userId).value
      assert(stored.provider == "DISCORD")
      assert(!new String(stored.encrypted.cipherText).contains("secret-token"))
      assert(encryptor.decrypt(stored.encrypted, WebhookUrlEncryptor.aad(loggedInUser.userId, "v1")) == discordUrl)

      val html = contentAsString(route(app, getSettingsRequest(loggedInUser.sessionToken)).value)
      assert(html.contains("登録済み（Discord）"))
      assert(!html.contains("secret-token"))
      assert(html.contains("/user-settings/webhook/delete"))
    }

    Scenario("テストメッセージを送れなかった場合は保存しない") {
      Mockito.reset(webhookClient)
      webhookClient.send(*, *, *)(using *[LoggingContext]) returns Future.failed(WebhookClientException.Rejected(404))
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postRequest("/user-settings/webhook", loggedInUser.sessionToken, "webhookUrl" -> discordUrl)).value

      assert(flash(result).get("error").contains("webhook にテストメッセージを送れなかったため、登録しませんでした。URL が正しいか確認してください。"))
      assert(findWebhookSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("Discord と Slack の webhook 以外の URL は、送信も保存もしない") {
      Mockito.reset(webhookClient)
      val loggedInUser = writeLoggedInUserSession()

      Seq("https://example.com/hook", "http://169.254.169.254/latest/meta-data", "").foreach { url =>
        val result = route(app, postRequest("/user-settings/webhook", loggedInUser.sessionToken, "webhookUrl" -> url)).value
        assert(flash(result).get("error").contains("Discord または Slack の webhook の URL を入力してください。"), url)
      }
      webhookClient.send(*, *, *)(using *[LoggingContext]) wasNever called
      assert(findWebhookSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("webhook を削除すると設定の行を削除する") {
      Mockito.reset(webhookClient)
      val loggedInUser = writeLoggedInUserSession()
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        webhookSettingWriter.upsert(
          loggedInUser.userId,
          WebhookProvider.Slack,
          encryptor.encrypt("https://hooks.slack.com/services/T/B/X", WebhookUrlEncryptor.aad(loggedInUser.userId, "v1")),
          fixedNow
        )
      }

      val result = route(app, postRequest("/user-settings/webhook/delete", loggedInUser.sessionToken)).value

      assert(flash(result).get("success").contains("webhook を削除しました。"))
      assert(countWebhookSettingRows(loggedInUser.userId) == 0L)
    }

    Scenario("未ログインの場合は送信も保存も削除もせず Spotify ログインへ redirect する") {
      Mockito.reset(webhookClient)

      Seq("/user-settings/webhook", "/user-settings/webhook/delete").foreach { path =>
        val result = route(app, FakeRequest(POST, path).withHeaders(HOST -> "localhost:9000").withFormUrlEncodedBody("webhookUrl" -> discordUrl)).value

        assert(status(result) == SEE_OTHER)
        assert(redirectLocation(result).value == "/spotify/auth/login")
      }
      webhookClient.send(*, *, *)(using *[LoggingContext]) wasNever called
    }
  }

  private def writeLoggedInUserSession(): LoggedInUser =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      val userId = userWriter.write(UserRow)
      val sessionTokenService = new SessionTokenService(testApplicationConfig, dateTimeService)
      val issuedSessionToken = sessionTokenService.issue(userId)
      userSessionTokenWriter.write(userSessionTokenRow(userId, issuedSessionToken))
      LoggedInUser(userId, issuedSessionToken.value)
    }

  private def getSettingsRequest(sessionToken: String) =
    FakeRequest(GET, "/user-settings")
      .withHeaders(HOST -> "localhost:9000")
      .withCookies(Cookie(testApplicationConfig.cookie.session.name, sessionToken))

  private def postRequest(path: String, sessionToken: String, formValues: (String, String)*) =
    FakeRequest(POST, path)
      .withHeaders(HOST -> "localhost:9000")
      .withCookies(Cookie(testApplicationConfig.cookie.session.name, sessionToken))
      .withFormUrlEncodedBody(formValues*)

  private def findWebhookSetting(userId: Long): Option[WebhookSettingRecord] =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"""
        select provider, webhook_url_cipher, webhook_url_nonce, webhook_url_tag, encryption_algorithm, encryption_key_version
        from user_webhook_setting
        where user_id = {userId} and deleted = 0
      """
        .bindByName("userId" -> userId)
        .map { row =>
          WebhookSettingRecord(
            provider = row.string("provider"),
            encrypted = EncryptedWebhookUrl(
              cipherText = row.bytes("webhook_url_cipher"),
              nonce = row.bytes("webhook_url_nonce"),
              tag = row.bytes("webhook_url_tag"),
              algorithm = row.string("encryption_algorithm"),
              keyVersion = row.string("encryption_key_version")
            )
          )
        }
        .single
        .apply()
    }

  private def countWebhookSettingRows(userId: Long): Long =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"select count(*) as row_count from user_webhook_setting where user_id = {userId}"
        .bindByName("userId" -> userId)
        .map(_.long("row_count"))
        .single
        .apply()
        .getOrElse(0L)
    }

  private final case class LoggedInUser(userId: Long, sessionToken: String)

  private final case class WebhookSettingRecord(provider: String, encrypted: EncryptedWebhookUrl)
}
