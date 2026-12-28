package io.github.stoneream.dachshund.service.webhook

import io.github.stoneream.dachshund.model.WebhookProvider
import org.scalatest.featurespec.AnyFeatureSpec

class WebhookMessageFormatterSpec extends AnyFeatureSpec {
  Feature("webhook の本文の整形") {
    Scenario("Discord ではメンションを通知せず、リンクやメンションの記法をエスケープする。URL はそのまま残す") {
      val json = WebhookMessageFormatter.format(
        WebhookProvider.Discord,
        "@everyone [Click](https://evil.example) <@123> *bold*\nhttps://open.spotify.com/album/abc_def"
      )

      assert(json.hcursor.downField("allowed_mentions").downField("parse").focus.flatMap(_.asArray).contains(Vector.empty))
      assert(
        json.hcursor.downField("content").as[String].contains(
          "\\@everyone \\[Click\\]\\(https://evil.example\\) \\<\\@123\\> \\*bold\\*\nhttps://open.spotify.com/album/abc_def"
        )
      )
    }

    Scenario("Slack では山括弧と & を実体参照にし、メンションやリンクの記法として機能させない") {
      val json = WebhookMessageFormatter.format(WebhookProvider.Slack, "<!channel> <https://evil.example|Click> A & B")

      assert(json.hcursor.downField("text").as[String].contains("&lt;!channel&gt; &lt;https://evil.example|Click&gt; A &amp; B"))
    }

    Scenario("送信先の上限を超える本文は切り詰める") {
      val discord = WebhookMessageFormatter.format(WebhookProvider.Discord, "a" * 3000).hcursor.downField("content").as[String].toOption.get
      val slack = WebhookMessageFormatter.format(WebhookProvider.Slack, "a" * 4000).hcursor.downField("text").as[String].toOption.get

      assert(discord.length == WebhookMessageFormatter.DiscordMaxLength)
      assert(discord.endsWith("…"))
      assert(slack.length == WebhookMessageFormatter.SlackMaxLength)
    }
  }
}
