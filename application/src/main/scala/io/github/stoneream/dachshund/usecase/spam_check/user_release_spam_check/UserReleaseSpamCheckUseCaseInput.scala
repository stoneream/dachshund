package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check

import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

import scala.concurrent.duration.FiniteDuration

/**
 * @param batchSize 1 回の実行で判定する対象の上限
 * @param processingLease 処理中の対象を、ほかの実行が取り出さないようにする期間
 */
final case class UserReleaseSpamCheckUseCaseInput(
    now: BusinessDateTime,
    batchSize: Int,
    processingLease: FiniteDuration
)
