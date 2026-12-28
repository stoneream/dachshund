package io.github.stoneream.dachshund.model

/**
 * webhook の送信先の種類
 */
enum WebhookProvider(val dbValue: String, val displayName: String) {
  case Discord extends WebhookProvider("DISCORD", "Discord")
  case Slack extends WebhookProvider("SLACK", "Slack")
}

object WebhookProvider {
  def fromDbValue(value: String): Option[WebhookProvider] =
    values.find(_.dbValue == value)
}
