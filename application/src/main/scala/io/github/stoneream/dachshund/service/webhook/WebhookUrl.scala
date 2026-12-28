package io.github.stoneream.dachshund.service.webhook

import io.github.stoneream.dachshund.model.WebhookProvider

import java.net.URI
import scala.util.Try

/**
 * 登録を許可する webhook の URL
 *
 * server と daemon から任意の宛先へ送信させないよう、Discord と Slack の webhook の URL だけを許可する。
 */
object WebhookUrl {
  val MaxLength: Int = 2048

  private val allowed: Seq[(WebhookProvider, String, String)] = Seq(
    (WebhookProvider.Discord, "discord.com", "/api/webhooks/"),
    (WebhookProvider.Slack, "hooks.slack.com", "/services/")
  )

  /**
   * 許可する URL であれば、送信先の種類を返す
   */
  def providerOf(url: String): Option[WebhookProvider] =
    if (url.isEmpty || url.length > MaxLength || url.exists(c => c.isWhitespace || c.isControl)) {
      None
    } else {
      Try(URI(url)).toOption.flatMap { uri =>
        allowed.collectFirst {
          case (provider, host, pathPrefix)
              if uri.getScheme == "https"
                && uri.getRawUserInfo == null
                && uri.getHost == host
                && uri.getPort == -1
                && uri.getRawFragment == null
                && Option(uri.getRawPath).exists(path => path.startsWith(pathPrefix) && path.length > pathPrefix.length && !path.contains(".."))
                && url.startsWith(s"https://$host$pathPrefix") =>
            provider
        }
      }
    }
}
