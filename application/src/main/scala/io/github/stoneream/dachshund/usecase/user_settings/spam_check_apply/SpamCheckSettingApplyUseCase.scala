package io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingSource
import io.github.stoneream.dachshund.infra.db.generated.UserSpamCheckSettingDbRow
import io.github.stoneream.dachshund.infra.db.reader.user_spam_check_setting.UserSpamCheckSettingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserSpamCheckSettingWriter
import io.github.stoneream.dachshund.lib.encrypt.anthropic.{AnthropicApiKeyEncryptionException, AnthropicApiKeyEncryptor}
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.application.spam_check_setting.SpamCheckModelCatalog
import io.github.stoneream.dachshund.service.claude.{ClaudeApiClient, ClaudeApiClientException}
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply.{SpamCheckSettingApplyUseCaseException as UseCaseException, SpamCheckSettingApplyUseCaseInput as UseCaseInput, SpamCheckSettingApplyUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future
import scala.util.control.NonFatal

/**
 * スパム判定に使う Anthropic の API キーと Claude のモデルを保存する
 *
 * API キーは、選んだモデルを使えるかを Claude API で確認してから暗号化して保存する。
 * API キーの入力がない場合は、登録済みのキーを変えずにモデルだけを変更する。
 */
@Singleton
class SpamCheckSettingApplyUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    userSpamCheckSettingReader: UserSpamCheckSettingReader,
    userSpamCheckSettingWriter: UserSpamCheckSettingWriter,
    claudeApiClient: ClaudeApiClient,
    anthropicApiKeyEncryptor: AnthropicApiKeyEncryptor,
    databaseExecutor: DatabaseExecutor,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {
  private given DefaultExecutor = defaultExecutor

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] =
    if (SpamCheckModelCatalog.find(input.modelCode).isEmpty) {
      Future.failed(UseCaseException.InvalidModel(input.modelCode))
    } else {
      for {
        existing <- findSetting(input.user.userId)
        _ <- input.apiKey match {
          case Some(apiKey) =>
            verifyApiKey(apiKey, input.modelCode).flatMap(_ => saveWithApiKey(input, apiKey))
          case None if existing.nonEmpty =>
            updateModel(input)
          case None =>
            Future.failed(UseCaseException.ApiKeyRequired)
        }
      } yield {
        info(
          "スパム判定の設定を保存しました",
          kv("userId", input.user.userId),
          kv("spamCheck.modelCode", input.modelCode),
          kv("spamCheck.apiKeyChanged", input.apiKey.nonEmpty)
        )
        UseCaseOutput()
      }
    }

  private def verifyApiKey(apiKey: String, modelCode: String)(using LoggingContext): Future[Unit] =
    claudeApiClient
      .verifyApiKey(apiKey, modelCode)
      .recoverWith {
        case ClaudeApiClientException.InvalidApiKey =>
          Future.failed(UseCaseException.InvalidApiKey)
        case ClaudeApiClientException.ModelNotAvailable =>
          Future.failed(UseCaseException.ModelNotAvailable(modelCode))
        case NonFatal(exception) =>
          Future.failed(UseCaseException.ApiKeyVerificationUnavailable(exception))
      }

  private def findSetting(userId: Long): Future[Option[UserSpamCheckSettingDbRow]] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        userSpamCheckSettingReader.find(userId)
      }
    }(using databaseExecutor)

  private def saveWithApiKey(input: UseCaseInput, apiKey: String): Future[Unit] =
    Future {
      val encrypted =
        try {
          anthropicApiKeyEncryptor.encrypt(
            apiKey,
            AnthropicApiKeyEncryptor.aad(input.user.userId, anthropicApiKeyEncryptor.keyVersion)
          )
        } catch {
          case exception: AnthropicApiKeyEncryptionException =>
            throw UseCaseException.EncryptionKeyNotConfigured(exception)
        }

      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userSpamCheckSettingWriter.upsert(
          UserSpamCheckSettingSource(
            userId = input.user.userId,
            anthropicApiKeyCipher = encrypted.cipherText,
            anthropicApiKeyNonce = encrypted.nonce,
            anthropicApiKeyTag = encrypted.tag,
            encryptionAlgorithm = encrypted.algorithm,
            encryptionKeyVersion = encrypted.keyVersion,
            modelCode = input.modelCode,
            createdAt = input.now,
            updatedAt = input.now,
            deletedAt = Option.empty,
            createdUser = AuditUser.User(input.user.userId),
            updatedUser = AuditUser.User(input.user.userId),
            deletedUser = AuditUser.Empty,
            deleted = 0L,
            lockVersion = 0L
          ).toUserSpamCheckSettingDbRow
        )
      }
      ()
    }(using databaseExecutor)

  private def updateModel(input: UseCaseInput): Future[Unit] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userSpamCheckSettingWriter.updateModelCode(
          userId = input.user.userId,
          modelCode = input.modelCode,
          updatedAt = input.now,
          updatedUser = AuditUser.User(input.user.userId)
        )
      }
      ()
    }(using databaseExecutor)
}
