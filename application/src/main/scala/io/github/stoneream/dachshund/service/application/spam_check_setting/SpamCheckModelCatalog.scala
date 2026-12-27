package io.github.stoneream.dachshund.service.application.spam_check_setting

/**
 * スパム判定に使える Claude のモデル
 *
 * @param inputPriceUsdPerMillionTokens 入力 100 万トークンあたりの単価(USD)
 * @param outputPriceUsdPerMillionTokens 出力 100 万トークンあたりの単価(USD)
 */
final case class SpamCheckModel(
    code: String,
    name: String,
    inputPriceUsdPerMillionTokens: BigDecimal,
    outputPriceUsdPerMillionTokens: BigDecimal
) {
  import SpamCheckModelCatalog.*

  def toOption: SpamCheckModelOption =
    SpamCheckModelOption(
      code = code,
      name = name,
      estimatedDailyMaxCostUsd =
        (inputPriceUsdPerMillionTokens * AssumedInputTokens + outputPriceUsdPerMillionTokens * AssumedOutputTokens) / 1000000 * DailyCheckLimit
    )
}

object SpamCheckModelCatalog {
  // 単価は Anthropic の公開価格(2026 年 12 月時点)。Claude Haiku 5.5 は入力 10 万トークン以下の場合の単価
  val Default: SpamCheckModel = SpamCheckModel("claude-opus-5-6", "Claude Opus 5.6", BigDecimal(4), BigDecimal(20))

  val All: Seq[SpamCheckModel] = Seq(
    Default,
    SpamCheckModel("claude-sonnet-5-6", "Claude Sonnet 5.6", BigDecimal(2), BigDecimal(10)),
    SpamCheckModel("claude-haiku-5-5", "Claude Haiku 5.5", BigDecimal("0.10"), BigDecimal("0.50"))
  )

  // 費用の目安に使う仮定の値。docs/discussion/新着リリースのスパム判定.md の「モデルと費用」と揃える
  val DailyCheckLimit: Int = 50
  val AssumedInputTokens: Int = 2000
  val AssumedOutputTokens: Int = 500

  def find(code: String): Option[SpamCheckModel] =
    All.find(_.code == code)

  def options: Seq[SpamCheckModelOption] =
    All.map(_.toOption)
}
