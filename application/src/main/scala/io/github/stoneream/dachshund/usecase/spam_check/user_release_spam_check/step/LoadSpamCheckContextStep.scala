package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.step

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check.SpamCheckInputReader
import io.github.stoneream.dachshund.infra.db.reader.user_spam_check_setting.UserSpamCheckSettingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.lib.encrypt.anthropic.{AnthropicApiKeyEncryptor, EncryptedAnthropicApiKey}
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.service.claude.model.SpamCheckInput

import scala.concurrent.Future
import scala.util.Try

private[user_release_spam_check] object LoadSpamCheckContextStep {
  final case class Credential(apiKey: String, modelCode: String)

  enum CredentialResult {
    case Found(credential: Credential)
    case SettingNotFound
    case DecryptionFailed(cause: Throwable)
  }
}

/**
 * 判定に使う API キーとモデル、判定するリリースの情報を読み込む
 */
@Singleton
private[user_release_spam_check] class LoadSpamCheckContextStep @Inject() (
    databaseTransaction: DatabaseTransaction,
    userSpamCheckSettingReader: UserSpamCheckSettingReader,
    spamCheckInputReader: SpamCheckInputReader,
    anthropicApiKeyEncryptor: AnthropicApiKeyEncryptor,
    databaseExecutor: DatabaseExecutor
) {
  import LoadSpamCheckContextStep.*

  def loadCredential(userId: Long): Future[CredentialResult] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        userSpamCheckSettingReader.find(userId)
      } match {
        case None =>
          CredentialResult.SettingNotFound
        case Some(row) =>
          Try {
            anthropicApiKeyEncryptor.decrypt(
              EncryptedAnthropicApiKey(
                cipherText = row.anthropicApiKeyCipher,
                nonce = row.anthropicApiKeyNonce,
                tag = row.anthropicApiKeyTag,
                algorithm = row.encryptionAlgorithm,
                keyVersion = row.encryptionKeyVersion
              ),
              AnthropicApiKeyEncryptor.aad(userId, row.encryptionKeyVersion)
            )
          }.fold(
            cause => CredentialResult.DecryptionFailed(cause),
            apiKey => CredentialResult.Found(Credential(apiKey = apiKey, modelCode = row.modelCode))
          )
      }
    }(using databaseExecutor)

  def loadInput(userId: Long, artistReleaseId: Long): Future[Option[SpamCheckInput]] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        spamCheckInputReader.find(userId, artistReleaseId)
      }
    }(using databaseExecutor)
}
