package io.github.stoneream.dachshund.service.openrouter

sealed abstract class OpenRouterClientException(message: String, cause: Throwable = null) extends Exception(message, cause)

object OpenRouterClientException {
  case object InvalidApiKey extends OpenRouterClientException("OpenRouter API キーが無効です")

  case object RateLimited extends OpenRouterClientException("OpenRouter API が rate limit を返しました")

  final case class HttpError(statusCode: Int) extends OpenRouterClientException(s"OpenRouter API が $statusCode を返しました")

  final case class InvalidResponse(causeException: Throwable) extends OpenRouterClientException("OpenRouter API の応答が不正です", causeException)

  final case class Network(causeException: Throwable) extends OpenRouterClientException("OpenRouter API への接続に失敗しました", causeException)
}
