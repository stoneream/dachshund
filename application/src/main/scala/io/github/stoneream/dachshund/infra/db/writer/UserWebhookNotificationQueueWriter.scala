package io.github.stoneream.dachshund.infra.db.writer

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.model.{QueueJobStatus, WebhookNotificationType}
import scalikejdbc.*

@Singleton
class UserWebhookNotificationQueueWriter @Inject() () {

  /**
   * 通知を積む。dedupeKey が同じ通知が既にある場合は積まない
   *
   * @return 積んだ件数
   */
  def enqueue(
      userId: Long,
      notificationType: WebhookNotificationType,
      messageText: String,
      dedupeKey: Option[String],
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      insert into user_webhook_notification_queue (
        user_id,
        notification_type,
        message_text,
        dedupe_key,
        status,
        next_attempt_at,
        created_at,
        updated_at,
        created_user,
        updated_user
      ) values (
        {userId},
        {notificationType},
        {messageText},
        {dedupeKey},
        {scheduledStatus},
        {now},
        {now},
        {now},
        {auditUser},
        {auditUser}
      )
      on duplicate key update
        id = id
    """
      .bindByName(
        "userId" -> userId,
        "notificationType" -> notificationType.dbValue,
        "messageText" -> messageText,
        "dedupeKey" -> dedupeKey,
        "scheduledStatus" -> QueueJobStatus.Scheduled.dbValue,
        "now" -> now.toLocalDateTime,
        "auditUser" -> AuditUser.System.dbValue
      )
      .update
      .apply()

  /**
   * ロック期限を過ぎた処理中の通知を、送信待ちに戻す
   */
  def recoverStaleProcessing(now: BusinessDateTime)(using DBSession): Int =
    sql"""
      update
        user_webhook_notification_queue
      set
        status = {scheduledStatus},
        lock_token = '',
        locked_until = null,
        updated_at = {now},
        updated_user = {updatedUser},
        lock_version = lock_version + 1
      where
        status = {processingStatus}
        and locked_until < {now}
        and deleted = 0
    """
      .bindByName(
        "scheduledStatus" -> QueueJobStatus.Scheduled.dbValue,
        "processingStatus" -> QueueJobStatus.Processing.dbValue,
        "now" -> now.toLocalDateTime,
        "updatedUser" -> AuditUser.System.dbValue
      )
      .update
      .apply()

  def markSucceeded(id: Long, lockToken: String, now: BusinessDateTime)(using DBSession): Int =
    finishProcessing(id, lockToken, QueueJobStatus.Succeeded, errorType = None, nextAttemptAt = None, now)

  def markRetry(id: Long, lockToken: String, errorType: String, nextAttemptAt: BusinessDateTime, now: BusinessDateTime)(using DBSession): Int =
    finishProcessing(id, lockToken, QueueJobStatus.Scheduled, Some(errorType), Some(nextAttemptAt), now)

  def markFinished(id: Long, lockToken: String, status: QueueJobStatus, errorType: String, now: BusinessDateTime)(using DBSession): Int =
    finishProcessing(id, lockToken, status, Some(errorType), nextAttemptAt = None, now)

  private def finishProcessing(
      id: Long,
      lockToken: String,
      status: QueueJobStatus,
      errorType: Option[String],
      nextAttemptAt: Option[BusinessDateTime],
      now: BusinessDateTime
  )(using DBSession): Int = {
    val completedAt = if (status == QueueJobStatus.Scheduled) None else Some(now.toLocalDateTime)
    sql"""
      update
        user_webhook_notification_queue
      set
        status = {status},
        next_attempt_at = coalesce({nextAttemptAt}, next_attempt_at),
        last_failed_at = case when {hasError} then {now} else last_failed_at end,
        last_error_type = coalesce({errorType}, last_error_type),
        lock_token = '',
        locked_until = null,
        completed_at = {completedAt},
        updated_at = {now},
        updated_user = {updatedUser},
        lock_version = lock_version + 1
      where
        id = {id}
        and lock_token = {lockToken}
        and status = {processingStatus}
    """
      .bindByName(
        "status" -> status.dbValue,
        "nextAttemptAt" -> nextAttemptAt.map(_.toLocalDateTime),
        "hasError" -> errorType.nonEmpty,
        "errorType" -> errorType,
        "completedAt" -> completedAt,
        "now" -> now.toLocalDateTime,
        "updatedUser" -> AuditUser.System.dbValue,
        "id" -> id,
        "lockToken" -> lockToken,
        "processingStatus" -> QueueJobStatus.Processing.dbValue
      )
      .update
      .apply()
  }
}
