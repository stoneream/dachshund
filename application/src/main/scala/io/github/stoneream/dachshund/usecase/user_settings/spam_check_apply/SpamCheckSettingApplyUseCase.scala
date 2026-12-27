package io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserSpamCheckSettingSource
import io.github.stoneream.dachshund.infra.db.generated.UserSpamCheckSettingDbRow
import io.github.stoneream.dachshund.infra.db.reader.user_spam_check_setting.UserSpamCheckSettingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserSpamCheckSettingWriter
import io.github.stoneream.dachshund.lib.encrypt.openrouter.{OpenRouterApiKeyEncryptionException, OpenRouterApiKeyEncryptor}
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.application.spam_check_setting.SpamCheckModelCatalog
import io.github.stoneream.dachshund.service.openrouter.{OpenRouterClient, OpenRouterClientException}
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply.{SpamCheckSettingApplyUseCaseException as UseCaseException, SpamCheckSettingApplyUseCaseInput as UseCaseInput, SpamCheckSettingApplyUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future
import scala.util.control.NonFatal

/**
 * スパム判定に使う OpenRouter の API キーとモデルを保存する
 *
 * API キーは OpenRouter で有効性を確認してから暗号化して保存する。
 * API キーの入力がない場合は、登録済みのキーを変えずにモデルだけを変更する。
 */
@Singleton
class SpamCheckSettingApplyUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    userSpamCheckSettingReader: UserSpamCheckSettingReader,
    userSpamCheckSettingWriter: UserSpamCheckSettingWriter,
    spamCheckModelCatalog: SpamCheckModelCatalog,
    openRouterClient: OpenRouterClient,
    openRouterApiKeyEncryptor: OpenRouterApiKeyEncryptor,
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
    for {
      _ <- validateModel(input.modelCode)
      existing <- findSetting(input.user.userId)
      _ <- input.apiKey match {
        case Some(apiKey) =>
          verifyApiKey(apiKey).flatMap(_ => saveWithApiKey(input, apiKey))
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

  private def validateModel(modelCode: String)(using LoggingContext): Future[Unit] =
    spamCheckModelCatalog
      .selectableModels()
      .recoverWith { case NonFatal(exception) =>
        Future.failed(UseCaseException.ModelListUnavailable(exception))
      }
      .flatMap { options =>
        if (options.exists(_.code == modelCode)) Future.unit
        else Future.failed(UseCaseException.InvalidModel(modelCode))
      }

  private def verifyApiKey(apiKey: String)(using LoggingContext): Future[Unit] =
    openRouterClient
      .verifyApiKey(apiKey)
      .recoverWith {
        case OpenRouterClientException.InvalidApiKey =>
          Future.failed(UseCaseException.InvalidApiKey)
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
          openRouterApiKeyEncryptor.encrypt(
            apiKey,
            OpenRouterApiKeyEncryptor.aad(input.user.userId, openRouterApiKeyEncryptor.keyVersion)
          )
        } catch {
          case exception: OpenRouterApiKeyEncryptionException =>
            throw UseCaseException.EncryptionKeyNotConfigured(exception)
        }

      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userSpamCheckSettingWriter.upsert(
          UserSpamCheckSettingSource(
            userId = input.user.userId,
            openrouterApiKeyCipher = encrypted.cipherText,
            openrouterApiKeyNonce = encrypted.nonce,
            openrouterApiKeyTag = encrypted.tag,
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
