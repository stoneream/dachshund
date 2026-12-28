package io.github.stoneream.dachshund.usecase.spam_check.pending.exclude

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader.ReviewList
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserReleaseSpamCheckWriter
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.SpamCheckUserDecision
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.spam_check.pending.exclude.{SpamCheckPendingExcludeUseCaseException as UseCaseException, SpamCheckPendingExcludeUseCaseInput as UseCaseInput, SpamCheckPendingExcludeUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future
import scala.util.control.NonFatal

/**
 * 保留中のリリースを除外する。新着リリースイベントは作成しない
 */
@Singleton
class SpamCheckPendingExcludeUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    spamCheckReviewReader: SpamCheckReviewReader,
    userReleaseSpamCheckWriter: UserReleaseSpamCheckWriter,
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
        spamCheckReviewReader.lockTarget(ReviewList.Pending, input.user.userId, input.spamCheckId).map { target =>
          userReleaseSpamCheckWriter.markUserDecision(target.spamCheckId, input.user.userId, SpamCheckUserDecision.Exclude, input.now)
        }
      }
    }(using databaseExecutor)
      .recoverWith { case NonFatal(cause) => Future.failed(UseCaseException.Unexpected(cause)) }(using defaultExecutor)
      .flatMap {
        case Some(_) =>
          info("保留中のリリースを除外しました", kv("userId", input.user.userId), kv("spamCheckId", input.spamCheckId))
          Future.successful(UseCaseOutput())
        case None =>
          Future.failed(UseCaseException.PendingReleaseNotFound)
      }(using defaultExecutor)
}
