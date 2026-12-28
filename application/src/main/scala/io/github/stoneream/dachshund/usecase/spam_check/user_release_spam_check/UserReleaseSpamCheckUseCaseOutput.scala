package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check

/**
 * @param judgedCount 判定できた件数
 * @param retryCount 失敗し、後で再試行する件数
 * @param skippedCount 判定しないことが確定した件数(上限超過、拒否、再試行の上限到達など)
 * @param blockedCount API キーやモデルの問題で判定できなかった件数
 */
final case class UserReleaseSpamCheckUseCaseOutput(
    enqueuedCount: Int,
    judgedCount: Int,
    retryCount: Int,
    skippedCount: Int,
    blockedCount: Int
)
