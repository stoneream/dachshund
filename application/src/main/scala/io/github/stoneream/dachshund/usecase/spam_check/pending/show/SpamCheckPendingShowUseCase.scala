package io.github.stoneream.dachshund.usecase.spam_check.pending.show

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader.ReviewList
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.common.NewReleaseList
import io.github.stoneream.dachshund.usecase.spam_check.pending.show.{SpamCheckPendingShowUseCaseException as UseCaseException, SpamCheckPendingShowUseCaseInput as UseCaseInput, SpamCheckPendingShowUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future

/**
 * スパム判定で保留したリリースを一覧にする
 */
@Singleton
class SpamCheckPendingShowUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    spamCheckReviewReader: SpamCheckReviewReader,
    databaseExecutor: DatabaseExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {
  private val ListLimit = 200

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] =
    Future {
      val releases = databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        spamCheckReviewReader.findReleases(ReviewList.Pending, input.user.userId, ListLimit)
      }
      UseCaseOutput(
        user = input.user,
        releaseMonths = NewReleaseList.group(
          releases.map { release =>
            release.releaseDate -> NewReleaseList.Release(
              artistReleaseId = release.artistReleaseId,
              releaseName = release.releaseName,
              releaseType = release.releaseType,
              labelName = release.labelName,
              spotifyUrl = release.spotifyUrl,
              primaryImageUrl = release.primaryImageUrl,
              sourceArtistName = release.sourceArtistName
            )
          }
        ),
        judgements = releases.map { release =>
          release.artistReleaseId -> UseCaseOutput.Judgement(release.spamCheckId, release.shortReason, release.detailReason)
        }.toMap,
        successMessage = input.successMessage,
        errorMessage = input.errorMessage
      )
    }(using databaseExecutor)
}
