package io.github.stoneream.dachshund.service.application.spam_check_setting

import scala.math.BigDecimal.RoundingMode

/**
 * @param estimatedDailyMaxCostUsd 1 日の判定件数の上限まで判定した場合の費用の目安(USD)。OpenRouter の手数料を含まない
 */
final case class SpamCheckModelOption(
    code: String,
    name: String,
    estimatedDailyMaxCostUsd: BigDecimal
) {
  def estimatedDailyMaxCostLabel: String = {
    val rounded = estimatedDailyMaxCostUsd.setScale(2, RoundingMode.HALF_UP)
    if (estimatedDailyMaxCostUsd == 0) "$0"
    else if (rounded == 0) "$0.01 未満"
    else "約 $" + rounded.toString
  }
}
