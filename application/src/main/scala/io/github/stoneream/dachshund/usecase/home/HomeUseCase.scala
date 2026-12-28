package io.github.stoneream.dachshund.usecase.home

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.infra.db.reader.home.HomeNewReleaseReader
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader.ReviewList
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.home.{HomeUseCaseException => UseCaseException, HomeUseCaseInput => UseCaseInput, HomeUseCaseOutput => UseCaseOutput}
import io.github.stoneream.dachshund.usecase.home.HomeUseCaseOutput.HomeUser
import io.github.stoneream.dachshund.usecase.common.NewReleaseList

import java.time.LocalTime
import scala.concurrent.duration.*
import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class HomeUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    homeNewReleaseReader: HomeNewReleaseReader,
    spamCheckReviewReader: SpamCheckReviewReader,
    databaseExecutor: DatabaseExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] = {
    info("home ユースケースを実行します", kv("input", input))
    input.userSessionContext match {
      case UserSessionContext.NotLoggedIn =>
        Future.successful(
          UseCaseOutput(
            now = input.now,
            user = None,
            newReleaseMonths = Seq.empty,
            pendingSpamCheckCount = 0
          )
        )
      case user: UserSessionContext.NormalUser =>
        Future {
          val releasedTo = input.now.toLocalDate.atTime(LocalTime.MAX)
          val releasedFrom = input.now.minus(30.days).toLocalDate.atStartOfDay()
          val releases = databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
            homeNewReleaseReader.findRecentReleases(
              userId = user.userId,
              releasedFrom = releasedFrom,
              releasedTo = releasedTo,
              limit = 200
            )
          }
          val pendingSpamCheckCount = databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
            spamCheckReviewReader.countReleases(ReviewList.Pending, user.userId)
          }
          UseCaseOutput(
            now = input.now,
            user = Some(HomeUser(userId = user.userId, displayName = user.displayName)),
            newReleaseMonths = NewReleaseList.group(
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
            pendingSpamCheckCount = pendingSpamCheckCount
          )
        }(using databaseExecutor)
    }
  }
}
