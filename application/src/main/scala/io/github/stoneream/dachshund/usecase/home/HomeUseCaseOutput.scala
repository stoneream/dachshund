package io.github.stoneream.dachshund.usecase.home

import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.usecase.common.NewReleaseList

/**
 * @param pendingSpamCheckCount スパム判定で保留中のリリースの件数
 */
final case class HomeUseCaseOutput(
    now: BusinessDateTime,
    user: Option[HomeUseCaseOutput.HomeUser],
    newReleaseMonths: Seq[NewReleaseList.Month],
    pendingSpamCheckCount: Int
)

object HomeUseCaseOutput {
  final case class HomeUser(
      userId: Long,
      displayName: String
  )
}
