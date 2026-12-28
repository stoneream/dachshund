package io.github.stoneream.dachshund.service.claude

sealed abstract class ClaudeApiClientException(message: String, cause: Throwable = null) extends Exception(message, cause)

object ClaudeApiClientException {
  case object InvalidApiKey extends ClaudeApiClientException("Claude API の API キーが無効です")

  case object ModelNotAvailable extends ClaudeApiClientException("指定したモデルをこの API キーで使えません")

  case object RateLimited extends ClaudeApiClientException("Claude API が rate limit を返しました")

  final case class HttpError(statusCode: Int) extends ClaudeApiClientException(s"Claude API が $statusCode を返しました")

  case object Refused extends ClaudeApiClientException("Claude API が判定を拒否しました")

  case object SchemaEnforcementFailed extends ClaudeApiClientException("Claude API の出力が指定した形式に合いませんでした")

  final case class IncompleteOutput(stopReason: String) extends ClaudeApiClientException(s"Claude API の出力が完了しませんでした: $stopReason")

  final case class InvalidOutput(causeException: Throwable) extends ClaudeApiClientException("Claude API の出力を解釈できませんでした", causeException)

  final case class Unavailable(causeException: Throwable) extends ClaudeApiClientException("Claude API に接続できませんでした", causeException)
}
