package io.github.stoneream.dachshund.usecase.spotify.user_new_release_events_sync.step

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserNewReleaseEventSource
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.service.application.new_release_event.UserNewReleaseEventCreator
import io.github.stoneream.dachshund.usecase.spotify.user_new_release_events_sync.step.WriteMissingUserNewReleaseEventsStep.Result

import scala.concurrent.Future

private[user_new_release_events_sync] object WriteMissingUserNewReleaseEventsStep {
  final case class Result(
      createdCount: Int,
      notificationQueueCreatedCount: Int
  )
}

@Singleton
private[user_new_release_events_sync] class WriteMissingUserNewReleaseEventsStep @Inject() (
    databaseTransaction: DatabaseTransaction,
    userNewReleaseEventCreator: UserNewReleaseEventCreator,
    databaseExecutor: DatabaseExecutor
) {
  def run(
      targets: Seq[UserNewReleaseEventSource],
      detectionSyncCode: String,
      detectedAt: BusinessDateTime
  ): Future[Result] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        targets.foldLeft(Result(createdCount = 0, notificationQueueCreatedCount = 0)) { (result, target) =>
          val created = userNewReleaseEventCreator.create(target, detectionSyncCode, detectedAt, AuditUser.System)
          result.copy(
            createdCount = result.createdCount + (if (created.created) 1 else 0),
            notificationQueueCreatedCount = result.notificationQueueCreatedCount + created.notificationQueueCreatedCount
          )
        }
      }
    }(using databaseExecutor)
}
