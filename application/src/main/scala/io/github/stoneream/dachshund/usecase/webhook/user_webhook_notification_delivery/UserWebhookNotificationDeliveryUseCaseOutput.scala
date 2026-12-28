package io.github.stoneream.dachshund.usecase.webhook.user_webhook_notification_delivery

/**
 * @param sentCount 送信できた件数
 * @param retryCount 失敗し、後で再送する件数
 * @param failedCount 送信先が受け付けなかったか、再送の上限に達した件数
 * @param skippedCount webhook の削除などで送らなかった件数
 */
final case class UserWebhookNotificationDeliveryUseCaseOutput(
    sentCount: Int,
    retryCount: Int,
    failedCount: Int,
    skippedCount: Int
)
