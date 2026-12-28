package io.github.stoneream.dachshund.service.webhook

import io.github.stoneream.dachshund.model.WebhookProvider
import org.scalatest.featurespec.AnyFeatureSpec

class WebhookUrlSpec extends AnyFeatureSpec {
  Feature("登録を許可する webhook の URL") {
    Scenario("Discord と Slack の webhook の URL は、送信先の種類を返す") {
      assert(WebhookUrl.providerOf("https://discord.com/api/webhooks/123/token-abc").contains(WebhookProvider.Discord))
      assert(WebhookUrl.providerOf("https://discord.com/api/webhooks/123/token-abc?thread_id=1").contains(WebhookProvider.Discord))
      assert(WebhookUrl.providerOf("https://hooks.slack.com/services/T000/B000/XXXX").contains(WebhookProvider.Slack))
    }

    Scenario("ほかの宛先や、宛先を偽る URL は許可しない") {
      val rejected = Seq(
        "",
        "http://discord.com/api/webhooks/123/token",
        "https://discord.com/api/webhooks/",
        "https://discord.com/api/other/123",
        "https://discord.com.evil.example/api/webhooks/123/token",
        "https://evil.example/https://discord.com/api/webhooks/123/token",
        "https://discord.com@evil.example/api/webhooks/123/token",
        "https://discord.com:8443/api/webhooks/123/token",
        "https://discord.com/api/webhooks/../../evil",
        "https://discord.com/api/webhooks/123/token#fragment",
        "https://discord.com/api/webhooks/123/token with-space",
        "https://hooks.slack.com/workflows/T000/B000",
        "https://example.com/services/T000/B000/XXXX",
        "https://discord.com/api/webhooks/" + "a" * WebhookUrl.MaxLength
      )
      rejected.foreach(url => assert(WebhookUrl.providerOf(url).isEmpty, url))
    }
  }
}
