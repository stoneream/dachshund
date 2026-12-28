package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check

sealed abstract class UserReleaseSpamCheckUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object UserReleaseSpamCheckUseCaseException {
  final case class Unexpected(cause: Throwable) extends UserReleaseSpamCheckUseCaseException("Unexpected use case error", cause)
}
