package io.github.stoneream.dachshund.usecase.user_settings.webhook_delete

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserWebhookSettingWriter
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.user_settings.webhook_delete.{WebhookSettingDeleteUseCaseException as UseCaseException, WebhookSettingDeleteUseCaseInput as UseCaseInput, WebhookSettingDeleteUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future

/**
 * webhook を削除し、URL の暗号文を残さない。送信待ちの通知は、送信ジョブが送らずに終える
 */
@Singleton
class WebhookSettingDeleteUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    userWebhookSettingWriter: UserWebhookSettingWriter,
    databaseExecutor: DatabaseExecutor,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        userWebhookSettingWriter.delete(input.user.userId)
      }
    }(using databaseExecutor).map { deletedCount =>
      info("webhook を削除しました", kv("userId", input.user.userId), kv("webhook.deletedCount", deletedCount))
      UseCaseOutput()
    }(using defaultExecutor)
}
