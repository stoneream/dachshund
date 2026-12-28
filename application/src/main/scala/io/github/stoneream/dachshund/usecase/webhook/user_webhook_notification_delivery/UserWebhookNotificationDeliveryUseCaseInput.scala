package io.github.stoneream.dachshund.usecase.webhook.user_webhook_notification_delivery

import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

import scala.concurrent.duration.FiniteDuration

/**
 * @param batchSize 1 回の実行で送る通知の上限
 * @param processingLease 処理中の通知を、ほかの実行が取り出さないようにする期間
 */
final case class UserWebhookNotificationDeliveryUseCaseInput(
    now: BusinessDateTime,
    batchSize: Int,
    processingLease: FiniteDuration
)
