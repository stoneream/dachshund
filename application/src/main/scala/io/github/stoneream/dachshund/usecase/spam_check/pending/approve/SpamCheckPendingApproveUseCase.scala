package io.github.stoneream.dachshund.usecase.spam_check.pending.approve

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserNewReleaseEventSource
import io.github.stoneream.dachshund.infra.db.reader.spam_check_pending.SpamCheckPendingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserReleaseSpamCheckWriter
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.SpamCheckUserDecision
import io.github.stoneream.dachshund.service.application.new_release_event.UserNewReleaseEventCreator
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.spam_check.pending.approve.{SpamCheckPendingApproveUseCaseException as UseCaseException, SpamCheckPendingApproveUseCaseInput as UseCaseInput, SpamCheckPendingApproveUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future
import scala.util.control.NonFatal

/**
 * 保留中のリリースについて、新着リリースイベントを作成して playlist へ追加する。
 * 新着リリースイベントの通常の作成と違い、リリース日が 30 日より前でも作成する
 */
@Singleton
class SpamCheckPendingApproveUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    spamCheckPendingReader: SpamCheckPendingReader,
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
  private val DetectionSyncCode = "spam-check-pending-approve"

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        spamCheckPendingReader.lockPendingTarget(input.user.userId, input.spamCheckId).map { target =>
          userReleaseSpamCheckWriter.markUserDecision(target.spamCheckId, input.user.userId, SpamCheckUserDecision.AddToPlaylist, input.now)
          userNewReleaseEventCreator.create(
            target = UserNewReleaseEventSource(
              userId = input.user.userId,
              artistReleaseId = target.artistReleaseId,
              spotifyReleaseCode = target.spotifyReleaseCode,
              sourceSpotifyArtistCode = target.sourceSpotifyArtistCode,
              detectedAt = input.now,
              detectionSyncCode = DetectionSyncCode,
              createdAt = input.now,
              updatedAt = input.now,
              deletedAt = None,
              createdUser = AuditUser.User(input.user.userId),
              updatedUser = AuditUser.User(input.user.userId),
              deletedUser = AuditUser.Empty,
              deleted = 0L,
              lockVersion = 0L
            ),
            detectionSyncCode = DetectionSyncCode,
            detectedAt = input.now,
            auditUser = AuditUser.User(input.user.userId)
          )
        }
      }
    }(using databaseExecutor)
      .recoverWith { case NonFatal(cause) => Future.failed(UseCaseException.Unexpected(cause)) }(using defaultExecutor)
      .flatMap {
        case Some(created) =>
          info(
            "保留中のリリースを playlist へ追加しました",
            kv("userId", input.user.userId),
            kv("spamCheckId", input.spamCheckId),
            kv("spamCheck.notificationQueueCreatedCount", created.notificationQueueCreatedCount)
          )
          Future.successful(UseCaseOutput(playlistQueued = created.notificationQueueCreatedCount > 0))
        case None =>
          Future.failed(UseCaseException.PendingReleaseNotFound)
      }(using defaultExecutor)
}
