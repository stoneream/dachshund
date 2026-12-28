package io.github.stoneream.dachshund.usecase.spam_check.excluded.restore

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader.ReviewList
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserReleaseSpamCheckWriter
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.application.new_release_event.UserNewReleaseEventCreator
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.spam_check.excluded.restore.{SpamCheckExcludedRestoreUseCaseException as UseCaseException, SpamCheckExcludedRestoreUseCaseInput as UseCaseInput, SpamCheckExcludedRestoreUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future
import scala.util.control.NonFatal

/**
 * 除外したリリースの除外を取り消し、新着リリースイベントを作成して playlist へ追加する。
 * 新着リリースイベントの通常の作成と違い、リリース日が 30 日より前でも作成する
 */
@Singleton
class SpamCheckExcludedRestoreUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    spamCheckReviewReader: SpamCheckReviewReader,
    userReleaseSpamCheckWriter: UserReleaseSpamCheckWriter,
    userNewReleaseEventCreator: UserNewReleaseEventCreator,
    databaseExecutor: DatabaseExecutor,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {
  private val DetectionSyncCode = "spam-check-excluded-restore"

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        spamCheckReviewReader.lockTarget(ReviewList.Excluded, input.user.userId, input.spamCheckId).map { target =>
          userReleaseSpamCheckWriter.markRestored(target.spamCheckId, input.user.userId, input.now)
          userNewReleaseEventCreator.createByUser(
            userId = input.user.userId,
            artistReleaseId = target.artistReleaseId,
            spotifyReleaseCode = target.spotifyReleaseCode,
            sourceSpotifyArtistCode = target.sourceSpotifyArtistCode,
            detectionSyncCode = DetectionSyncCode,
            now = input.now
          )
        }
      }
    }(using databaseExecutor)
      .recoverWith { case NonFatal(cause) => Future.failed(UseCaseException.Unexpected(cause)) }(using defaultExecutor)
      .flatMap {
        case Some(created) =>
          info(
            "除外したリリースの除外を取り消しました",
            kv("userId", input.user.userId),
            kv("spamCheckId", input.spamCheckId),
            kv("spamCheck.notificationQueueCreatedCount", created.notificationQueueCreatedCount)
          )
          Future.successful(UseCaseOutput(playlistQueued = created.notificationQueueCreatedCount > 0))
        case None =>
          Future.failed(UseCaseException.ExcludedReleaseNotFound)
      }(using defaultExecutor)
}
