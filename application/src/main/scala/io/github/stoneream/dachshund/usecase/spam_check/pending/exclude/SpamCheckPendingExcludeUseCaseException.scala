package io.github.stoneream.dachshund.usecase.spam_check.pending.exclude

sealed abstract class SpamCheckPendingExcludeUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object SpamCheckPendingExcludeUseCaseException {

  /**
   * ユーザーの保留中のリリースに、指定した判定 ID がない。ほかのユーザーの判定や、判断済みの判定を指定した場合も含む
   */
  case object PendingReleaseNotFound extends SpamCheckPendingExcludeUseCaseException("Pending release not found")

  final case class Unexpected(cause: Throwable) extends SpamCheckPendingExcludeUseCaseException("Unexpected use case error", cause)
}
