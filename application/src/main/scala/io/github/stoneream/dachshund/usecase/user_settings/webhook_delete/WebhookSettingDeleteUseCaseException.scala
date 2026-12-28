package io.github.stoneream.dachshund.usecase.user_settings.webhook_delete

sealed abstract class WebhookSettingDeleteUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object WebhookSettingDeleteUseCaseException {
  final case class Unexpected(cause: Throwable) extends WebhookSettingDeleteUseCaseException("Unexpected use case error", cause)
}
