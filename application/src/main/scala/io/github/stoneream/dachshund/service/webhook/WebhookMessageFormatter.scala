package io.github.stoneream.dachshund.service.webhook

import io.circe.Json
import io.github.stoneream.dachshund.model.WebhookProvider

/**
 * 送信先の種類によらない平文の本文を、送信先に合わせた JSON にする
 *
 * リリース名などは第三者が自由に設定できるため、メンションやリンクの記法として機能しないようにする。
 */
object WebhookMessageFormatter {
  // Discord の content の上限は 2000 文字
  val DiscordMaxLength: Int = 2000

  // Slack の text は長すぎると切り詰められるため、余裕をもって制限する
  val SlackMaxLength: Int = 3000

  private val urlPattern = "https?://[^\\s<>\\[\\]()]+".r
  private val discordMarkdownCharacters = Set('\\', '*', '_', '~', '`', '|', '[', ']', '(', ')', '<', '>', '#', '-', '@')

  def format(provider: WebhookProvider, text: String): Json =
    provider match {
      case WebhookProvider.Discord =>
        Json.obj(
          "content" -> Json.fromString(truncate(escapeOutsideUrls(text, escapeDiscord), DiscordMaxLength)),
          // メンションを通知として機能させない
          "allowed_mentions" -> Json.obj("parse" -> Json.arr())
        )
      case WebhookProvider.Slack =>
        Json.obj(
          "text" -> Json.fromString(truncate(escapeSlack(text), SlackMaxLength))
        )
    }

  // Slack は <!channel> や <@U...> のように山括弧でメンションやリンクを表すため、山括弧と & を実体参照にする
  private def escapeSlack(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

  // URL にバックスラッシュを挟むとリンクとして機能しなくなるため、URL 以外の部分だけをエスケープする
  private def escapeOutsideUrls(text: String, escape: String => String): String = {
    val builder = new StringBuilder
    var last = 0
    urlPattern.findAllMatchIn(text).foreach { m =>
      builder.append(escape(text.substring(last, m.start)))
      builder.append(m.matched)
      last = m.end
    }
    builder.append(escape(text.substring(last)))
    builder.toString
  }

  private def escapeDiscord(text: String): String =
    text.flatMap(c => if (discordMarkdownCharacters.contains(c)) s"\\$c" else c.toString)

  private def truncate(text: String, maxLength: Int): String =
    if (text.length <= maxLength) text
    else text.take(maxLength - 1) + "…"
}
