package io.github.stoneream.dachshund.usecase.spam_check.excluded.show

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.usecase.common.NewReleaseList

/**
 * @param releaseMonths 除外したリリース。トップページの新着リリース一覧と同じ並び
 * @param judgements 除外したリリースごとの判定。キーはアーティストリリース ID
 */
final case class SpamCheckExcludedShowUseCaseOutput(
    user: UserSessionContext.NormalUser,
    releaseMonths: Seq[NewReleaseList.Month],
    judgements: Map[Long, SpamCheckExcludedShowUseCaseOutput.Judgement],
    successMessage: Option[String],
    errorMessage: Option[String]
)

object SpamCheckExcludedShowUseCaseOutput {

  /**
   * @param spamCheckId 除外を取り消すときに使う判定 ID
   * @param excludedByUser 保留中画面でユーザーが除外したか。false の場合は SPAM と判定して除外した
   */
  final case class Judgement(
      spamCheckId: Long,
      shortReason: String,
      detailReason: String,
      excludedByUser: Boolean
  )
}
