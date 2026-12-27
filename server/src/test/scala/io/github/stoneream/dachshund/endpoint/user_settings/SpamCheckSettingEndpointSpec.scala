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
import io.github.stoneream.dachshund.lib.encrypt.openrouter.{EncryptedOpenRouterApiKey, OpenRouterApiKeyEncryptor}
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.module.{ApplicationModule, DatabaseInitializer}
import io.github.stoneream.dachshund.service.openrouter.{OpenRouterClient, OpenRouterClientException}
import io.github.stoneream.dachshund.service.openrouter.model.OpenRouterModel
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

  private val openRouterClient = mock[OpenRouterClient]
  private val encryptor = new OpenRouterApiKeyEncryptor(testApplicationConfig)

  override protected lazy val app: Application = GuiceApplicationBuilder()
    .disable[ApplicationModule]
    .overrides(
      bind[ApplicationConfig].toInstance(testApplicationConfig),
      bind[DateTimeService].toInstance(dateTimeService),
      bind[OpenRouterClient].toInstance(openRouterClient),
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

  private val opusModel = OpenRouterModel("anthropic/claude-opus-5.6", "Anthropic: Claude Opus 5.6", BigDecimal("0.000004"), BigDecimal("0.00002"), supportsStructuredOutputs = true)
  private val cheapModel = OpenRouterModel("deepseek/deepseek-v4.1-flash", "DeepSeek: V4.1 Flash", BigDecimal("0.00000002"), BigDecimal("0.0000001"), supportsStructuredOutputs = true)
  private val noStructuredOutputsModel =
    OpenRouterModel("vendor/no-structured-outputs", "Vendor: No Structured Outputs", BigDecimal("0.000001"), BigDecimal("0.000001"), supportsStructuredOutputs = false)
  private val batchModel = OpenRouterModel("anthropic/claude-opus-5.6:batch", "Anthropic: Claude Opus 5.6 (batch)", BigDecimal("0.000002"), BigDecimal("0.00001"), supportsStructuredOutputs = true)
  private val allModels = Seq(opusModel, cheapModel, noStructuredOutputsModel, batchModel)

  Feature("スパム判定の設定") {
    Scenario("未登録の場合は構造化出力に対応したモデルを費用の目安つきで表示し、既定のモデルを選択する") {
      resetOpenRouterClient()
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, getSettingsRequest(loggedInUser.sessionToken)).value
      val html = contentAsString(result)

      assert(status(result) == OK)
      assert(html.contains("""<form class="settings-form" method="post" action="/user-settings/spam-check">"""))
      assert(html.contains("""name="openRouterApiKey""""))
      assert(html.contains("""placeholder="sk-or-...""""))
      assert(html.contains("""<option value="anthropic/claude-opus-5.6" selected>Anthropic: Claude Opus 5.6（約 $0.90）</option>"""))
      assert(html.contains("""<option value="deepseek/deepseek-v4.1-flash" >DeepSeek: V4.1 Flash（$0.01 未満）</option>"""))
      assert(!html.contains("vendor/no-structured-outputs"))
      assert(!html.contains("anthropic/claude-opus-5.6:batch"))
      assert(!html.contains("/user-settings/spam-check/delete"))
    }

    Scenario("登録済みの場合は保存済みのモデルを選択し、API キーの削除ボタンを表示する") {
      resetOpenRouterClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-or-stored", modelCode = cheapModel.code)

      val html = contentAsString(route(app, getSettingsRequest(loggedInUser.sessionToken)).value)

      assert(html.contains("""<option value="deepseek/deepseek-v4.1-flash" selected>"""))
      assert(html.contains("""placeholder="登録済み（変更する場合だけ入力）""""))
      assert(html.contains("""<form class="settings-delete-form" method="post" action="/user-settings/spam-check/delete">"""))
      assert(!html.contains("sk-or-stored"))
    }

    Scenario("モデル一覧を取得できない場合もほかの設定は表示し、取得できなかったことを知らせる") {
      resetOpenRouterClient()
      openRouterClient.listModels()(using *[LoggingContext]) returns Future.failed(OpenRouterClientException.HttpError(503))
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, getSettingsRequest(loggedInUser.sessionToken)).value
      val html = contentAsString(result)

      assert(status(result) == OK)
      assert(html.contains("""name="newReleasePlaylistEnabled""""))
      assert(html.contains("OpenRouter のモデル一覧を取得できませんでした。"))
      assert(!html.contains("""action="/user-settings/spam-check">"""))
    }

    Scenario("API キーを確認してから暗号化し、モデルとあわせて保存する") {
      resetOpenRouterClient()
      openRouterClient.verifyApiKey("sk-or-new")(using *[LoggingContext]) returns Future.successful(())
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "openRouterApiKey" -> " sk-or-new ", "spamCheckModelCode" -> opusModel.code)).value

      assert(status(result) == SEE_OTHER)
      assert(redirectLocation(result).value == "/user-settings")
      assert(flash(result).get("success").contains("スパム判定の設定を保存しました。"))
      val stored = findSpamCheckSetting(loggedInUser.userId).value
      assert(stored.modelCode == opusModel.code)
      assert(!new String(stored.encrypted.cipherText).contains("sk-or-new"))
      assert(encryptor.decrypt(stored.encrypted, OpenRouterApiKeyEncryptor.aad(loggedInUser.userId, "v1")) == "sk-or-new")
      assert(stored.updatedUser == s"user:${loggedInUser.userId}")
    }

    Scenario("API キーが無効な場合は保存しない") {
      resetOpenRouterClient()
      openRouterClient.verifyApiKey("sk-or-invalid")(using *[LoggingContext]) returns Future.failed(OpenRouterClientException.InvalidApiKey)
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "openRouterApiKey" -> "sk-or-invalid", "spamCheckModelCode" -> opusModel.code)).value

      assert(status(result) == SEE_OTHER)
      assert(flash(result).get("error").contains("OpenRouter の API キーが無効です。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("API キーを確認できない場合は保存しない") {
      resetOpenRouterClient()
      openRouterClient.verifyApiKey("sk-or-new")(using *[LoggingContext]) returns Future.failed(OpenRouterClientException.Network(new RuntimeException("down")))
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "openRouterApiKey" -> "sk-or-new", "spamCheckModelCode" -> opusModel.code)).value

      assert(flash(result).get("error").contains("OpenRouter の API キーを確認できませんでした。時間をおいて再度お試しください。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("未登録で API キーを入力せずに保存した場合は、キーの入力を求める") {
      resetOpenRouterClient()
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "openRouterApiKey" -> "  ", "spamCheckModelCode" -> opusModel.code)).value

      assert(flash(result).get("error").contains("OpenRouter の API キーを入力してください。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
      openRouterClient.verifyApiKey(*)(using *[LoggingContext]) wasNever called
    }

    Scenario("登録済みで API キーを入力せずに保存した場合は、キーを変えずにモデルだけを変更する") {
      resetOpenRouterClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-or-stored", modelCode = opusModel.code)

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "openRouterApiKey" -> "", "spamCheckModelCode" -> cheapModel.code)).value

      assert(flash(result).get("success").contains("スパム判定の設定を保存しました。"))
      val stored = findSpamCheckSetting(loggedInUser.userId).value
      assert(stored.modelCode == cheapModel.code)
      assert(encryptor.decrypt(stored.encrypted, OpenRouterApiKeyEncryptor.aad(loggedInUser.userId, "v1")) == "sk-or-stored")
      openRouterClient.verifyApiKey(*)(using *[LoggingContext]) wasNever called
    }

    Scenario("構造化出力に対応しないモデルとバッチ処理用の項目は保存できない") {
      resetOpenRouterClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-or-stored", modelCode = opusModel.code)

      Seq(noStructuredOutputsModel.code, batchModel.code, "").foreach { modelCode =>
        val result = route(app, postApplyRequest(loggedInUser.sessionToken, "spamCheckModelCode" -> modelCode)).value

        assert(flash(result).get("error").contains("選択したモデルは利用できません。別のモデルを選んでください。"))
      }
      assert(findSpamCheckSetting(loggedInUser.userId).value.modelCode == opusModel.code)
    }

    Scenario("モデル一覧を取得できない場合は保存しない") {
      resetOpenRouterClient()
      openRouterClient.listModels()(using *[LoggingContext]) returns Future.failed(OpenRouterClientException.RateLimited)
      val loggedInUser = writeLoggedInUserSession()

      val result = route(app, postApplyRequest(loggedInUser.sessionToken, "openRouterApiKey" -> "sk-or-new", "spamCheckModelCode" -> opusModel.code)).value

      assert(flash(result).get("error").contains("OpenRouter のモデル一覧を取得できませんでした。時間をおいて再度お試しください。"))
      assert(findSpamCheckSetting(loggedInUser.userId).isEmpty)
    }

    Scenario("API キーを削除すると設定の行を削除する") {
      resetOpenRouterClient()
      val loggedInUser = writeLoggedInUserSession()
      writeSpamCheckSetting(loggedInUser.userId, apiKey = "sk-or-stored", modelCode = opusModel.code)

      val result = route(app, postRequest("/user-settings/spam-check/delete", loggedInUser.sessionToken)).value

      assert(status(result) == SEE_OTHER)
      assert(redirectLocation(result).value == "/user-settings")
      assert(flash(result).get("success").contains("スパム判定の API キーを削除しました。"))
      assert(countSpamCheckSettingRows(loggedInUser.userId) == 0)
    }

    Scenario("未ログインの場合は保存も削除もせず Spotify ログインへ redirect する") {
      resetOpenRouterClient()

      Seq("/user-settings/spam-check", "/user-settings/spam-check/delete").foreach { path =>
        val result = route(app, FakeRequest(POST, path).withHeaders(HOST -> "localhost:9000").withFormUrlEncodedBody("spamCheckModelCode" -> opusModel.code)).value

        assert(status(result) == SEE_OTHER)
        assert(redirectLocation(result).value == "/spotify/auth/login")
      }
      openRouterClient.verifyApiKey(*)(using *[LoggingContext]) wasNever called
    }
  }

  private def resetOpenRouterClient(): Unit = {
    Mockito.reset(openRouterClient)
    openRouterClient.listModels()(using *[LoggingContext]) returns Future.successful(allModels)
  }

  private def writeLoggedInUserSession(): LoggedInUser =
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      val userId = userWriter.write(UserRow)
      val sessionTokenService = new SessionTokenService(testApplicationConfig, dateTimeService)
      val issuedSessionToken = sessionTokenService.issue(userId)
      userSessionTokenWriter.write(userSessionTokenRow(userId, issuedSessionToken))
      LoggedInUser(userId, issuedSessionToken.value)
    }

  private def writeSpamCheckSetting(userId: Long, apiKey: String, modelCode: String): Unit = {
    val encrypted = encryptor.encrypt(apiKey, OpenRouterApiKeyEncryptor.aad(userId, encryptor.keyVersion))
    databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
      spamCheckSettingWriter.upsert(
        UserSpamCheckSettingSource(
          userId = userId,
          openrouterApiKeyCipher = encrypted.cipherText,
          openrouterApiKeyNonce = encrypted.nonce,
          openrouterApiKeyTag = encrypted.tag,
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
          openrouter_api_key_cipher,
          openrouter_api_key_nonce,
          openrouter_api_key_tag,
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
            encrypted = EncryptedOpenRouterApiKey(
              cipherText = row.bytes("openrouter_api_key_cipher"),
              nonce = row.bytes("openrouter_api_key_nonce"),
              tag = row.bytes("openrouter_api_key_tag"),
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
      encrypted: EncryptedOpenRouterApiKey,
      modelCode: String,
      updatedUser: String
  )
}
