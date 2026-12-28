package io.github.stoneream.dachshund.endpoint.user_settings

import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.endpoint.home.HomeEndpointFixture.*
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingSource
import io.github.stoneream.dachshund.infra.db.transaction.DatabaseRole
import io.github.stoneream.dachshund.infra.db.writer.{SpotifyUserWriter, UserSessionTokenWriter, UserSpamCheckSettingWriter}
import io.github.stoneream.dachshund.lib.auth.SessionTokenService
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.lib.encrypt.anthropic.{AnthropicApiKeyEncryptor, EncryptedAnthropicApiKey}
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.module.{ApplicationModule, DatabaseInitializer}
import io.github.stoneream.dachshund.service.claude.{ClaudeApiClient, ClaudeApiClientException}
import io.github.stoneream.dachshund.service.spotify.auth.access_token.{SpotifyAuthorizationCodeAccessTokenProvider, SpotifyAuthorizationCodeAccessTokenProviderImpl}
import io.github.stoneream.dachshund.service.spotify.client.{SpotifyClient, SpotifyClientImpl}
import io.github.stoneream.dachshund.service.spotify.oauth_client.{SpotifyOAuthClient, SpotifyOAuthClientImpl}
import io.github.stoneream.dachshund.service.spotify.user_profile_client.{SpotifyUserProfileClient, SpotifyUserProfileClientImpl}
import io.github.stoneream.dachshund.test.lib.PlayApplicationDatabaseSupport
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

class SpamCheckSettingEndpointSpec extends AnyFeatureSpec with PlayApplicationDatabaseSupport with OptionValues with IdiomaticMockito {
  private val dateTimeService = mock[DateTimeService]
  dateTimeService.now() returns fixedNow

  private val claudeApiClient = mock[ClaudeApiClient]
  private val encryptor = new AnthropicApiKeyEncryptor(testApplicationConfig)

  override protected lazy val app: Application = GuiceApplicationBuilder()
    .disable[ApplicationModule]
    .overrides(
      bind[ApplicationConfig].toInstance(testApplicationConfig),
      bind[DateTimeService].toInstance(dateTimeService),
      bind[ClaudeApiClient].toInstance(claudeApiClient),
      bind[SpotifyOAuthClient].to[SpotifyOAuthClientImpl],
      bind[SpotifyUserProfileClient].to[SpotifyUserProfileClientImpl],
      bind[SpotifyAuthorizationCodeAccessTokenProvider].to[SpotifyAuthorizationCodeAccessTokenProviderImpl],
      bind[SpotifyClient].to[SpotifyClientImpl],
      bind[DatabaseInitializer].toSelf.eagerly()
    )
    .build()

  private val userWriter = new SpotifyUserWriter
  private val userSessionTokenWriter = new UserSessionTokenWriter
  private val spamCheckSettingWriter = new UserSpamCheckSettingWriter

  private val opus = "claude-opus-5-6"
  private val haiku = "claude-haiku-5-5"

  Feature("スパム判定の設定") {
    Scenario("未登録の場合は Claude のモデルを費用の目安つきで表示し、Claude Opus 5.6 を選択する") {
      resetClaudeApiClient()
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, getSettingsRequest(loggedInUser.sessionToken)).value
      val html = contentAsString(result)

      assert(status(result) == OK)
      assert(html.contains("""<form class="settings-form" method="post" action="/user-settings/spam-check">"""))
      assert(html.contains("""name="anthropicApiKey""""))
      assert(html.contains("""placeholder="sk-ant-...""""))
      assert(html.contains("""<option value="claude-opus-5-6" selected>Claude Opus 5.6（約 $0.018）</option>"""))
      assert(html.contains("""<option value="claude-sonnet-5-6" >Claude Sonnet 5.6（約 $0.009）</option>"""))
      assert(html.contains("""<option value="claude-haiku-5-5" >Claude Haiku 5.5（$0.001 未満）</option>"""))
      assert(!html.contains("/user-settings/spam-check/delete"))
    }

    Scenario("登録済みの場合は保存済みのモデルを選択し、キーの値を表示せずに削除ボタンを表示する") {
      resetClaudeApiClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-ant-stored", modelCode = haiku)

      val html = contentAsString(route(app, getSettingsRequest(loggedInUser.sessionToken)).value)

      assert(html.contains("""<option value="claude-haiku-5-5" selected>"""))
      assert(html.contains("""placeholder="登録済み（変更する場合だけ入力）""""))
      assert(html.contains("""<form class="settings-delete-form" method="post" action="/user-settings/spam-check/delete">"""))
      assert(!html.contains("sk-ant-stored"))
    }

    Scenario("選んだモデルを使えるかを API キーで確認してから、暗号化してモデルとあわせて保存する") {
      resetClaudeApiClient()
      claudeApiClient.verifyApiKey("sk-ant-new", haiku)(using *[LoggingContext]) returns Future.successful(())
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> " sk-ant-new ", "spamCheckModelCode" -> haiku)).value

      assert(status(result) == SEE_OTHER)
      assert(redirectLocation(result).value == "/user-settings")
      assert(flash(result).get("success").contains("スパム判定の設定を保存しました。"))
      val stored = findSpamCheckSetting(loggedInUser.userId).value
      assert(stored.modelCode == haiku)
      assert(!new String(stored.encrypted.cipherText).contains("sk-ant-new"))
      assert(encryptor.decrypt(stored.encrypted, AnthropicApiKeyEncryptor.aad(loggedInUser.userId, "v1")) == "sk-ant-new")
      assert(stored.updatedUser == s"user:${loggedInUser.userId}")
    }

    Scenario("API キーが無効な場合は保存しない") {
      resetClaudeApiClient()
      claudeApiClient.verifyApiKey("sk-ant-invalid", opus)(using *[LoggingContext]) returns Future.failed(ClaudeApiClientException.InvalidApiKey)
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> "sk-ant-invalid", "spamCheckModelCode" -> opus)).value

      assert(status(result) == SEE_OTHER)
      assert(flash(result).get("error").contains("Anthropic の API キーが無効です。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("API キーで選んだモデルを使えない場合は保存しない") {
      resetClaudeApiClient()
      claudeApiClient.verifyApiKey("sk-ant-new", opus)(using *[LoggingContext]) returns Future.failed(ClaudeApiClientException.ModelNotAvailable)
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> "sk-ant-new", "spamCheckModelCode" -> opus)).value

      assert(flash(result).get("error").contains("この API キーでは、選択したモデルを使えません。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("API キーを確認できない場合は保存しない") {
      resetClaudeApiClient()
      claudeApiClient.verifyApiKey("sk-ant-new", opus)(using *[LoggingContext]) returns Future.failed(
        ClaudeApiClientException.Unavailable(new RuntimeException("down"))
      )
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> "sk-ant-new", "spamCheckModelCode" -> opus)).value

      assert(flash(result).get("error").contains("Anthropic の API キーを確認できませんでした。時間をおいて再度お試しください。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("未登録で API キーを入力せずに保存した場合は、キーの入力を求める") {
      resetClaudeApiClient()
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> "  ", "spamCheckModelCode" -> opus)).value

      assert(flash(result).get("error").contains("Anthropic の API キーを入力してください。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
      claudeApiClient.verifyApiKey(*, *)(using *[LoggingContext]) wasNever called
    }

    Scenario("登録済みで API キーを入力せずに保存した場合は、キーを変えずにモデルだけを変更する") {
      resetClaudeApiClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-ant-stored", modelCode = opus)

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> "", "spamCheckModelCode" -> haiku)).value

      assert(flash(result).get("success").contains("スパム判定の設定を保存しました。"))
      val stored = findSpamCheckSetting(loggedInUser.userId).value
      assert(stored.modelCode == haiku)
      assert(encryptor.decrypt(stored.encrypted, AnthropicApiKeyEncryptor.aad(loggedInUser.userId, "v1")) == "sk-ant-stored")
      claudeApiClient.verifyApiKey(*, *)(using *[LoggingContext]) wasNever called
    }

    Scenario("選択肢にないモデルは保存できない") {
      resetClaudeApiClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-ant-stored", modelCode = opus)

      Seq("claude-unknown", "").foreach { modelCode =>
        val result = route(app, postApplyRequest(loggedInUser.sessionToken, "anthropicApiKey" -> "sk-ant-new", "spamCheckModelCode" -> modelCode)).value

        assert(flash(result).get("error").contains("選択したモデルは利用できません。別のモデルを選んでください。"))
      }
      assert(findSpamCheckSetting(loggedInUser.userId).value.modelCode == opus)
      claudeApiClient.verifyApiKey(*, *)(using *[LoggingContext]) wasNever called
    }

    Scenario("API キーを削除すると設定の行を削除する") {
      resetClaudeApiClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-ant-stored", modelCode = opus)

      val result = route(app, postRequest("/user-settings/spam-check/delete", loggedInUser.sessionToken)).value

      assert(status(result) == SEE_OTHER)
      assert(redirectLocation(result).value == "/user-settings")
      assert(flash(result).get("success").contains("スパム判定の API キーを削除しました。"))
      assert(countSpamCheckSettingRows(loggedInUser.userId) == 0)
    }

    Scenario("未ログインの場合は保存も削除もせず Spotify ログインへ redirect する") {
      resetClaudeApiClient()

      Seq("/user-settings/spam-check", "/user-settings/spam-check/delete").foreach { path =>
        val result = route(
          app,
          FakeRequest(POST, path).withHeaders(HOST -> "localhost:9000").withFormUrlEncodedBody("anthropicApiKey" -> "sk-ant-new", "spamCheckModelCode" -> opus)
        ).value

        assert(status(result) == SEE_OTHER)
        assert(redirectLocation(result).value == "/spotify/auth/login")
      }
      claudeApiClient.verifyApiKey(*, *)(using *[LoggingContext]) wasNever called
    }
  }

  private def resetClaudeApiClient(): Unit =
    Mockito.reset(claudeApiClient)

  private def writeLoggedInUserSession(): LoggedInUser =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      val userId = userWriter.write(UserRow)
      val sessionTokenService = new SessionTokenService(testApplicationConfig, dateTimeService)
      val issuedSessionToken = sessionTokenService.issue(userId)
      userSessionTokenWriter.write(userSessionTokenRow(userId, issuedSessionToken))
      LoggedInUser(userId, issuedSessionToken.value)
    }

  private def writeSpamCheckSetting(userId: Long, apiKey: String, modelCode: String): Unit = {
    val encrypted = encryptor.encrypt(apiKey, AnthropicApiKeyEncryptor.aad(userId, encryptor.keyVersion))
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      spamCheckSettingWriter.upsert(
        UserSpamCheckSettingSource(
          userId = userId,
          anthropicApiKeyCipher = encrypted.cipherText,
          anthropicApiKeyNonce = encrypted.nonce,
          anthropicApiKeyTag = encrypted.tag,
          encryptionAlgorithm = encrypted.algorithm,
          encryptionKeyVersion = encrypted.keyVersion,
          modelCode = modelCode,
          createdAt = fixedNow,
          updatedAt = fixedNow,
          deletedAt = None,
          createdUser = AuditUser.User(userId),
          updatedUser = AuditUser.User(userId),
          deletedUser = AuditUser.Empty,
          deleted = 0L,
          lockVersion = 0L
        ).toUserSpamCheckSettingDbRow
      )
    }
  }

  private def getSettingsRequest(sessionToken: String) =
    FakeRequest(GET, "/user-settings")
      .withHeaders(HOST -> "localhost:9000")
      .withCookies(Cookie(testApplicationConfig.cookie.session.name, sessionToken))

  private def postApplyRequest(sessionToken: String, formValues: (String, String)*) =
    postRequest("/user-settings/spam-check", sessionToken, formValues*)

  private def postRequest(path: String, sessionToken: String, formValues: (String, String)*) =
    FakeRequest(POST, path)
      .withHeaders(HOST -> "localhost:9000")
      .withCookies(Cookie(testApplicationConfig.cookie.session.name, sessionToken))
      .withFormUrlEncodedBody(formValues*)

  private def findSpamCheckSetting(userId: Long): Option[SpamCheckSettingRecord] =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"""
        select
          anthropic_api_key_cipher,
          anthropic_api_key_nonce,
          anthropic_api_key_tag,
          encryption_algorithm,
          encryption_key_version,
          model_code,
          updated_user
        from
          user_spam_check_setting
        where
          user_id = {userId}
          and deleted = 0
      """
        .bindByName("userId" -> userId)
        .map { row =>
          SpamCheckSettingRecord(
            encrypted = EncryptedAnthropicApiKey(
              cipherText = row.bytes("anthropic_api_key_cipher"),
              nonce = row.bytes("anthropic_api_key_nonce"),
              tag = row.bytes("anthropic_api_key_tag"),
              algorithm = row.string("encryption_algorithm"),
              keyVersion = row.string("encryption_key_version")
            ),
            modelCode = row.string("model_code"),
            updatedUser = row.string("updated_user")
          )
        }
        .single
        .apply()
    }

  private def countSpamCheckSettingRows(userId: Long): Long =
    NamedDB(testApplicationConfig.db.master.connectionPoolName).readOnly { implicit session =>
      sql"select count(*) as row_count from user_spam_check_setting where user_id = {userId}"
        .bindByName("userId" -> userId)
        .map(_.long("row_count"))
        .single
        .apply()
        .getOrElse(0L)
    }

  private final case class LoggedInUser(
      userId: Long,
      sessionToken: String
  )

  private final case class SpamCheckSettingRecord(
      encrypted: EncryptedAnthropicApiKey,
      modelCode: String,
      updatedUser: String
  )
}
