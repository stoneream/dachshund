package io.github.stoneream.dachshund.usecase.spam_check.pending.show

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.usecase.common.NewReleaseList

/**
 * @param releaseMonths 保留中のリリース。トップページの新着リリース一覧と同じ並び
 * @param judgements 保留中のリリースごとの判定。キーはアーティストリリース ID
 */
final case class SpamCheckPendingShowUseCaseOutput(
    user: UserSessionContext.NormalUser,
    releaseMonths: Seq[NewReleaseList.Month],
    judgements: Map[Long, SpamCheckPendingShowUseCaseOutput.Judgement],
    successMessage: Option[String],
    errorMessage: Option[String]
)

object SpamCheckPendingShowUseCaseOutput {

  /**
   * @param spamCheckId 保留中のリリースを操作するときに使う判定 ID
   */
  final case class Judgement(
      spamCheckId: Long,
      shortReason: String,
      detailReason: String
  )
}
