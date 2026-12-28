package io.github.stoneream.dachshund.infra.db.reader.user_webhook_notification_queue

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.model.QueueJobStatus
import scalikejdbc.*

object UserWebhookNotificationQueueReader {

  /**
   * @param attemptCount 今回の試行を含めた試行回数
   */
  final case class ClaimedNotification(
      id: Long,
      userId: Long,
      notificationType: String,
      messageText: String,
      attemptCount: Int,
      lockToken: String
  )
}

@Singleton
class UserWebhookNotificationQueueReader @Inject() () {
  import UserWebhookNotificationQueueReader.*

  /**
   * 送信待ちの通知を取り出し、処理中にする
   */
  def claimDue(
      now: BusinessDateTime,
      batchSize: Int,
      lockToken: String,
      lockedUntil: BusinessDateTime
  )(using DBSession): Seq[ClaimedNotification] = {
    val targets =
      sql"""
        select
          id,
          user_id,
          notification_type,
          message_text,
          attempt_count
        from
          user_webhook_notification_queue
        where
          deleted = 0
          and status = {scheduledStatus}
          and next_attempt_at <= {now}
        order by
          next_attempt_at asc,
          id asc
        limit {batchSize}
        for update skip locked
      """
        .bindByName(
          "scheduledStatus" -> QueueJobStatus.Scheduled.dbValue,
          "now" -> now.toLocalDateTime,
          "batchSize" -> batchSize
        )
        .map(rs =>
          ClaimedNotification(
            id = rs.long("id"),
            userId = rs.long("user_id"),
            notificationType = rs.string("notification_type"),
            messageText = rs.string("message_text"),
            attemptCount = rs.int("attempt_count") + 1,
            lockToken = lockToken
          )
        )
        .list
        .apply()

    if (targets.nonEmpty) {
      // sqls.in と名前付きの値は混ぜられないため、値はすべて補間で渡す
      sql"""
        update
          user_webhook_notification_queue
        set
          status = ${QueueJobStatus.Processing.dbValue},
          attempt_count = attempt_count + 1,
          last_attempted_at = ${now.toLocalDateTime},
          lock_token = ${lockToken},
          locked_until = ${lockedUntil.toLocalDateTime},
          updated_at = ${now.toLocalDateTime},
          updated_user = ${AuditUser.System.dbValue},
          lock_version = lock_version + 1
        where
          ${sqls.in(sqls"id", targets.map(_.id))}
      """.update
        .apply()
    }
    targets
  }
}
