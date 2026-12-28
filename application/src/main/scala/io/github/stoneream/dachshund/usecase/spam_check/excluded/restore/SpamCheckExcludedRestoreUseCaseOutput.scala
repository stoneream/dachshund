package io.github.stoneream.dachshund.usecase.spam_check.excluded.restore

/**
 * @param playlistQueued playlist 通知キューを作成したか。playlist 設定が無効な場合は false
 */
final case class SpamCheckExcludedRestoreUseCaseOutput(
    playlistQueued: Boolean
)
