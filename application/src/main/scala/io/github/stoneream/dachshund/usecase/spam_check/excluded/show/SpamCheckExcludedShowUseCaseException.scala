package io.github.stoneream.dachshund.usecase.spam_check.excluded.show

sealed abstract class SpamCheckExcludedShowUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object SpamCheckExcludedShowUseCaseException {
  final case class Unexpected(cause: Throwable) extends SpamCheckExcludedShowUseCaseException("Unexpected use case error", cause)
}
