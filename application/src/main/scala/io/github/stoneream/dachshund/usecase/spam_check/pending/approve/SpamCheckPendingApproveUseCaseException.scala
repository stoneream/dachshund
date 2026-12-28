package io.github.stoneream.dachshund.usecase.spam_check.pending.approve

sealed abstract class SpamCheckPendingApproveUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object SpamCheckPendingApproveUseCaseException {

  /**
   * ユーザーの保留中のリリースに、指定した判定 ID がない。ほかのユーザーの判定や、判断済みの判定を指定した場合も含む
   */
  case object PendingReleaseNotFound extends SpamCheckPendingApproveUseCaseException("Pending release not found")

  final case class Unexpected(cause: Throwable) extends SpamCheckPendingApproveUseCaseException("Unexpected use case error", cause)
}
