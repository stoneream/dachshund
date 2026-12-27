package io.github.stoneream.dachshund.service.openrouter.model

/**
 * @param promptPricePerToken 入力 1 トークンあたりの単価(USD)
 * @param completionPricePerToken 出力 1 トークンあたりの単価(USD)
 */
final case class OpenRouterModel(
    code: String,
    name: String,
    promptPricePerToken: BigDecimal,
    completionPricePerToken: BigDecimal,
    supportsStructuredOutputs: Boolean
)
