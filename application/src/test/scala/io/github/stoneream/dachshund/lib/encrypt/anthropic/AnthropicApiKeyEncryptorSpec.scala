package io.github.stoneream.dachshund.lib.encrypt.anthropic

import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import org.scalatest.featurespec.AnyFeatureSpec

import javax.crypto.AEADBadTagException

class AnthropicApiKeyEncryptorSpec extends AnyFeatureSpec {
  Feature("Anthropic API キーの暗号化") {
    Scenario("暗号化した API キーを同じ AAD で復号できる") {
      val encryptor = new AnthropicApiKeyEncryptor(TestApplicationConfig())
      val aad = AnthropicApiKeyEncryptor.aad(userId = 1L, keyVersion = encryptor.keyVersion)

      val encrypted = encryptor.encrypt("sk-ant-secret", aad)

      assert(!new String(encrypted.cipherText).contains("sk-ant-secret"))
      assert(encrypted.nonce.length == 12)
      assert(encrypted.tag.length == 16)
      assert(encrypted.algorithm == "AES-256-GCM")
      assert(encrypted.keyVersion == "v1")
      assert(encryptor.decrypt(encrypted, aad) == "sk-ant-secret")
    }

    Scenario("別のユーザーの AAD では復号できない") {
      val encryptor = new AnthropicApiKeyEncryptor(TestApplicationConfig())
      val encrypted = encryptor.encrypt("sk-ant-secret", AnthropicApiKeyEncryptor.aad(1L, "v1"))

      assertThrows[AEADBadTagException] {
        encryptor.decrypt(encrypted, AnthropicApiKeyEncryptor.aad(2L, "v1"))
      }
    }

    Scenario("暗号化キーが未設定の場合は暗号化の時点で失敗する") {
      val base = TestApplicationConfig()
      val config = base.copy(anthropic = base.anthropic.copy(apiKey = base.anthropic.apiKey.copy(encryptionKey = "")))
      val encryptor = new AnthropicApiKeyEncryptor(config)

      assertThrows[AnthropicApiKeyEncryptionException] {
        encryptor.encrypt("sk-ant-secret", AnthropicApiKeyEncryptor.aad(1L, "v1"))
      }
    }
  }
}
