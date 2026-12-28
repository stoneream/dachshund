package io.github.stoneream.dachshund.service.webhook

/**
 * webhook の送信の失敗
 *
 * 例外のメッセージや原因に URL が含まれないよう、送信ライブラリの例外は原因として持たない。
 */
abstract sealed class WebhookClientException(override val getMessage: String) extends Exception(getMessage, null, false, false)

object WebhookClientException {

  /** 送信先が要求を受け付けなかった。webhook の削除などで、再送しても成功しない */
  final case class Rejected(status: Int) extends WebhookClientException(s"webhook が要求を受け付けませんでした: status=$status")

  final case class RateLimited(status: Int) extends WebhookClientException(s"webhook の送信が制限されました: status=$status")

  final case class HttpError(status: Int) extends WebhookClientException(s"webhook の送信先でエラーが発生しました: status=$status")

  final case class Unavailable(failureClass: String) extends WebhookClientException(s"webhook に接続できませんでした: $failureClass")

  case object InvalidUrl extends WebhookClientException("webhook の URL が許可されていません")
}
