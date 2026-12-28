package io.github.stoneream.dachshund.lib.encrypt.webhook

import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import org.scalatest.featurespec.AnyFeatureSpec

import javax.crypto.AEADBadTagException

class WebhookUrlEncryptorSpec extends AnyFeatureSpec {
  Feature("webhook URL の暗号化") {
    Scenario("暗号化した URL を同じ AAD で復号できる") {
      val encryptor = new WebhookUrlEncryptor(TestApplicationConfig())
      val aad = WebhookUrlEncryptor.aad(userId = 1L, keyVersion = encryptor.keyVersion)

      val encrypted = encryptor.encrypt("https://discord.com/api/webhooks/1/secret", aad)

      assert(!new String(encrypted.cipherText).contains("https://discord.com/api/webhooks/1/secret"))
      assert(encrypted.nonce.length == 12)
      assert(encrypted.tag.length == 16)
      assert(encrypted.algorithm == "AES-256-GCM")
      assert(encrypted.keyVersion == "v1")
      assert(encryptor.decrypt(encrypted, aad) == "https://discord.com/api/webhooks/1/secret")
    }

    Scenario("別のユーザーの AAD では復号できない") {
      val encryptor = new WebhookUrlEncryptor(TestApplicationConfig())
      val encrypted = encryptor.encrypt("https://discord.com/api/webhooks/1/secret", WebhookUrlEncryptor.aad(1L, "v1"))

      assertThrows[AEADBadTagException] {
        encryptor.decrypt(encrypted, WebhookUrlEncryptor.aad(2L, "v1"))
      }
    }

    Scenario("暗号化キーが未設定の場合は暗号化の時点で失敗する") {
      val base = TestApplicationConfig()
      val config = base.copy(webhook = base.webhook.copy(url = base.webhook.url.copy(encryptionKey = "")))
      val encryptor = new WebhookUrlEncryptor(config)

      assertThrows[WebhookUrlEncryptionException] {
        encryptor.encrypt("https://discord.com/api/webhooks/1/secret", WebhookUrlEncryptor.aad(1L, "v1"))
      }
    }
  }
}
