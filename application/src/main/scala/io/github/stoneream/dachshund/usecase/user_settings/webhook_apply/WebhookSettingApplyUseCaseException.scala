package io.github.stoneream.dachshund.usecase.user_settings.webhook_apply

abstract sealed class WebhookSettingApplyUseCaseException(
    override val getMessage: String,
    cause: Throwable = null
) extends Exception(getMessage, cause)

object WebhookSettingApplyUseCaseException {

  /** Discord または Slack の webhook の URL ではない */
  case object UnsupportedUrl extends WebhookSettingApplyUseCaseException("webhook の URL が許可されていません")

  /** テストメッセージを送れなかった。送信先が受け付けなかった場合を含む */
  final case class TestDeliveryFailed(failureClass: String) extends WebhookSettingApplyUseCaseException(s"webhook にテストメッセージを送れませんでした: $failureClass")

  final case class EncryptionKeyNotConfigured(causeException: Throwable)
      extends WebhookSettingApplyUseCaseException("webhook URL の暗号化キーが設定されていません", causeException)
}
