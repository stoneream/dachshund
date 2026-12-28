package io.github.stoneream.dachshund.usecase.user_settings.webhook_apply

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserWebhookSettingWriter
import io.github.stoneream.dachshund.lib.encrypt.webhook.{EncryptedWebhookUrl, WebhookUrlEncryptionException, WebhookUrlEncryptor}
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.WebhookProvider
import io.github.stoneream.dachshund.service.webhook.{WebhookClient, WebhookUrl}
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.user_settings.webhook_apply.{WebhookSettingApplyUseCaseException as UseCaseException, WebhookSettingApplyUseCaseInput as UseCaseInput, WebhookSettingApplyUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future
import scala.util.control.NonFatal

/**
 * スパム判定の通知を送る webhook を登録する
 *
 * テストメッセージの送信に成功した場合だけ、URL を暗号化して保存する。URL はログに出力しない。
 */
@Singleton
class WebhookSettingApplyUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    userWebhookSettingWriter: UserWebhookSettingWriter,
    webhookUrlEncryptor: WebhookUrlEncryptor,
    webhookClient: WebhookClient,
    databaseExecutor: DatabaseExecutor,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {
  import WebhookSettingApplyUseCase.*

  private given DefaultExecutor = defaultExecutor

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] =
    WebhookUrl.providerOf(input.webhookUrl) match {
      case None =>
        Future.failed(UseCaseException.UnsupportedUrl)
      case Some(provider) =>
        for {
          // 送信に成功してから保存できないと分かることがないよう、先に暗号化する
          encrypted <- Future.fromTry(scala.util.Try(encrypt(input)))
          _ <- webhookClient.send(provider, input.webhookUrl, TestMessage).recoverWith { case NonFatal(exception) =>
            Future.failed(UseCaseException.TestDeliveryFailed(exception.getClass.getSimpleName))
          }
          _ <- save(input, provider, encrypted)
        } yield {
          info("webhook を登録しました", kv("userId", input.user.userId), kv("webhook.provider", provider.dbValue))
          UseCaseOutput(provider)
        }
    }

  private def encrypt(input: UseCaseInput): EncryptedWebhookUrl =
    try {
      webhookUrlEncryptor.encrypt(input.webhookUrl, WebhookUrlEncryptor.aad(input.user.userId, webhookUrlEncryptor.keyVersion))
    } catch {
      case exception: WebhookUrlEncryptionException =>
        throw UseCaseException.EncryptionKeyNotConfigured(exception)
    }

  private def save(input: UseCaseInput, provider: WebhookProvider, encrypted: EncryptedWebhookUrl): Future[Unit] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userWebhookSettingWriter.upsert(input.user.userId, provider, encrypted, input.now)
      }
      ()
    }(using databaseExecutor)
}

object WebhookSettingApplyUseCase {
  val TestMessage: String = "Dachshund からのテスト送信です。スパム判定で保留したリリースなどを、この宛先に通知します。"
}
