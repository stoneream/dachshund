package io.github.stoneream.dachshund.usecase.webhook.user_webhook_notification_delivery

sealed abstract class UserWebhookNotificationDeliveryUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object UserWebhookNotificationDeliveryUseCaseException {
  final case class Unexpected(cause: Throwable) extends UserWebhookNotificationDeliveryUseCaseException("Unexpected use case error", cause)
}
