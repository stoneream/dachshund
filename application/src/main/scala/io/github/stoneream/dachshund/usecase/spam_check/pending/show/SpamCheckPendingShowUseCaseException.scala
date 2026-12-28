package io.github.stoneream.dachshund.usecase.spam_check.pending.show

sealed abstract class SpamCheckPendingShowUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object SpamCheckPendingShowUseCaseException {
  final case class Unexpected(cause: Throwable) extends SpamCheckPendingShowUseCaseException("Unexpected use case error", cause)
}
