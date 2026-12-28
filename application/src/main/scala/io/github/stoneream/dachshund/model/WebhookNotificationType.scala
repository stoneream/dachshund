package io.github.stoneream.dachshund.model

/**
 * webhook で送る通知の種別
 */
enum WebhookNotificationType(val dbValue: String) {

  /** スパム判定で UNKNOWN と判定し、リリースを保留した */
  case SpamCheckPending extends WebhookNotificationType("SPAM_CHECK_PENDING")

  /** スパム判定の再試行が上限に達し、判定せずに終えた */
  case SpamCheckGaveUp extends WebhookNotificationType("SPAM_CHECK_GAVE_UP")

  /** スパム判定の API キーが認証エラーになった */
  case SpamCheckInvalidApiKey extends WebhookNotificationType("SPAM_CHECK_INVALID_API_KEY")

  /** スパム判定に選んだモデルを API キーで使えなかった */
  case SpamCheckModelNotAvailable extends WebhookNotificationType("SPAM_CHECK_MODEL_NOT_AVAILABLE")
}

object WebhookNotificationType {
  def fromDbValue(value: String): Option[WebhookNotificationType] =
    values.find(_.dbValue == value)
}
