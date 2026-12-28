package io.github.stoneream.dachshund.service.application.spam_check_setting

import scala.math.BigDecimal.RoundingMode

/**
 * @param estimatedCostPerCheckUsd 1 件を判定する費用の目安(USD)
 */
final case class SpamCheckModelOption(
    code: String,
    name: String,
    estimatedCostPerCheckUsd: BigDecimal
) {
  def estimatedCostPerCheckLabel: String = {
    val rounded = estimatedCostPerCheckUsd.setScale(3, RoundingMode.HALF_UP)
    if (estimatedCostPerCheckUsd == 0) "$0"
    else if (rounded == 0) "$0.001 未満"
    else "約 $" + rounded.toString
  }
}
