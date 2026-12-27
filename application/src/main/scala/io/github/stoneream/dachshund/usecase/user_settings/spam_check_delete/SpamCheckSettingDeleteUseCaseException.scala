package io.github.stoneream.dachshund.usecase.user_settings.spam_check_delete

sealed abstract class SpamCheckSettingDeleteUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object SpamCheckSettingDeleteUseCaseException {
  final case class Unexpected(cause: Throwable) extends SpamCheckSettingDeleteUseCaseException("Unexpected use case error", cause)
}
