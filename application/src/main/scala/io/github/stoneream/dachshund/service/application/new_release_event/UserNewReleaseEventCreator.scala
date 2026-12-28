package io.github.stoneream.dachshund.service.application.new_release_event

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserNewReleaseEventDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserNewReleaseNotificationDeliveryQueueDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.{UserNewReleaseEventSource, UserNewReleaseNotificationDeliveryQueueSource}
import io.github.stoneream.dachshund.infra.db.reader.user_playlist_setting.UserPlaylistSettingReader
import io.github.stoneream.dachshund.infra.db.writer.{UserNewReleaseEventsWriter, UserNewReleaseNotificationDeliveryQueueWriter}
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.model.{PlaylistUsageType, QueueJobStatus, ReleaseNotificationType}
import io.github.stoneream.dachshund.service.application.new_release_event.UserNewReleaseEventCreator.Result
import scalikejdbc.DBSession

object UserNewReleaseEventCreator {

  /**
   * @param created 新着リリースイベントを新しく作成したか
   * @param notificationQueueCreatedCount 作成した playlist 通知キューの件数
   */
  final case class Result(
      created: Boolean,
      notificationQueueCreatedCount: Int
  )
}

/**
 * 新着リリースイベントを作成し、playlist 設定が有効なユーザーについては同じ transaction で playlist 通知キューも作成する
 */
@Singleton
class UserNewReleaseEventCreator @Inject() (
    userNewReleaseEventsWriter: UserNewReleaseEventsWriter,
    userPlaylistSettingReader: UserPlaylistSettingReader,
    userNewReleaseNotificationDeliveryQueueWriter: UserNewReleaseNotificationDeliveryQueueWriter
) {
  def create(
      target: UserNewReleaseEventSource,
      detectionSyncCode: String,
      detectedAt: BusinessDateTime,
      auditUser: AuditUser
  )(using DBSession): Result = {
    val eventId = userNewReleaseEventsWriter.writeIfAbsentReturningId(
      target
        .copy(
          detectedAt = detectedAt,
          detectionSyncCode = detectionSyncCode,
          createdAt = detectedAt,
          updatedAt = detectedAt,
          createdUser = auditUser,
          updatedUser = auditUser
        )
        .toUserNewReleaseEventDbRow
    )

    Result(
      created = eventId.nonEmpty,
      notificationQueueCreatedCount = eventId.map(id => createPlaylistNotificationQueue(target.userId, id, detectedAt, auditUser)).getOrElse(0)
    )
  }

  private def createPlaylistNotificationQueue(
      userId: Long,
      userNewReleaseEventId: Long,
      now: BusinessDateTime,
      auditUser: AuditUser
  )(using DBSession): Int =
    userPlaylistSettingReader
      .findEnabled(
        userId = userId,
        playlistUsageType = PlaylistUsageType.NewReleaseNotification
      )
      .map { playlistSetting =>
        userNewReleaseNotificationDeliveryQueueWriter.write(
          UserNewReleaseNotificationDeliveryQueueSource(
            userNewReleaseEventId = userNewReleaseEventId,
            releaseNotificationType = ReleaseNotificationType.Playlist,
            playlistSettingId = playlistSetting.id,
            status = QueueJobStatus.Scheduled,
            nextAttemptAt = Some(now),
            attemptCount = 0,
            lastFailedAt = Option.empty,
            lastErrorType = "",
            lockToken = "",
            lockedUntil = Option.empty,
            lastAttemptedAt = Option.empty,
            completedAt = Option.empty,
            spotifySnapshotId = "",
            createdAt = now,
            updatedAt = now,
            deletedAt = Option.empty,
            createdUser = auditUser,
            updatedUser = auditUser,
            deletedUser = AuditUser.Empty,
            deleted = 0L,
            lockVersion = 0L
          ).toUserNewReleaseNotificationDeliveryQueueDbRow
        )
      }
      .getOrElse(0)
}
