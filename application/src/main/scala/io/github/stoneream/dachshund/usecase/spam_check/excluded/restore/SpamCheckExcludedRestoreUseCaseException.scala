package io.github.stoneream.dachshund.usecase.spam_check.excluded.restore

sealed abstract class SpamCheckExcludedRestoreUseCaseException(
    message: String,
    cause: Throwable = null
) extends Exception(message, cause)

object SpamCheckExcludedRestoreUseCaseException {

  /**
   * ユーザーの除外したリリースに、指定した判定 ID がない。ほかのユーザーの判定や、除外を取り消した判定を指定した場合も含む
   */
  case object ExcludedReleaseNotFound extends SpamCheckExcludedRestoreUseCaseException("Excluded release not found")

  final case class Unexpected(cause: Throwable) extends SpamCheckExcludedRestoreUseCaseException("Unexpected use case error", cause)
}
