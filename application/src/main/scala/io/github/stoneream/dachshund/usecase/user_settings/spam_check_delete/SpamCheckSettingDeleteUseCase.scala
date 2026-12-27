package io.github.stoneream.dachshund.usecase.user_settings.spam_check_delete

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserSpamCheckSettingWriter
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_delete.{SpamCheckSettingDeleteUseCaseException as UseCaseException, SpamCheckSettingDeleteUseCaseInput as UseCaseInput, SpamCheckSettingDeleteUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future

/**
 * スパム判定の設定を削除し、OpenRouter の API キーの暗号文を残さない
 */
@Singleton
class SpamCheckSettingDeleteUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    userSpamCheckSettingWriter: UserSpamCheckSettingWriter,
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
        userSpamCheckSettingWriter.delete(input.user.userId)
      }
    }(using databaseExecutor).map { deletedCount =>
      info("スパム判定の設定を削除しました", kv("userId", input.user.userId), kv("spamCheck.deletedCount", deletedCount))
      UseCaseOutput()
    }(using defaultExecutor)
}
