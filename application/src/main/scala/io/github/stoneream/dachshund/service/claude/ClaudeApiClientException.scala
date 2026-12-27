package io.github.stoneream.dachshund.service.claude

sealed abstract class ClaudeApiClientException(message: String, cause: Throwable = null) extends Exception(message, cause)

object ClaudeApiClientException {
  case object InvalidApiKey extends ClaudeApiClientException("Claude API の API キーが無効です")

  case object ModelNotAvailable extends ClaudeApiClientException("指定したモデルをこの API キーで使えません")

  case object RateLimited extends ClaudeApiClientException("Claude API が rate limit を返しました")

  final case class HttpError(statusCode: Int) extends ClaudeApiClientException(s"Claude API が $statusCode を返しました")

  final case class Unavailable(causeException: Throwable) extends ClaudeApiClientException("Claude API に接続できませんでした", causeException)
}
