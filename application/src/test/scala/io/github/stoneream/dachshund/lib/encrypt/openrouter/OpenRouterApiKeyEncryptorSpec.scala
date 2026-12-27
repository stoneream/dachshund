package io.github.stoneream.dachshund.lib.encrypt.openrouter

import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import org.scalatest.featurespec.AnyFeatureSpec

import javax.crypto.AEADBadTagException

class OpenRouterApiKeyEncryptorSpec extends AnyFeatureSpec {
  Feature("OpenRouter API キーの暗号化") {
    Scenario("暗号化した API キーを同じ AAD で復号できる") {
      val encryptor = new OpenRouterApiKeyEncryptor(TestApplicationConfig())
      val aad = OpenRouterApiKeyEncryptor.aad(userId = 1L, keyVersion = encryptor.keyVersion)

      val encrypted = encryptor.encrypt("sk-or-secret", aad)

      assert(!new String(encrypted.cipherText).contains("sk-or-secret"))
      assert(encrypted.nonce.length == 12)
      assert(encrypted.tag.length == 16)
      assert(encrypted.algorithm == "AES-256-GCM")
      assert(encrypted.keyVersion == "v1")
      assert(encryptor.decrypt(encrypted, aad) == "sk-or-secret")
    }

    Scenario("別のユーザーの AAD では復号できない") {
      val encryptor = new OpenRouterApiKeyEncryptor(TestApplicationConfig())
      val encrypted = encryptor.encrypt("sk-or-secret", OpenRouterApiKeyEncryptor.aad(1L, "v1"))

      assertThrows[AEADBadTagException] {
        encryptor.decrypt(encrypted, OpenRouterApiKeyEncryptor.aad(2L, "v1"))
      }
    }

    Scenario("暗号化キーが未設定の場合は暗号化の時点で失敗する") {
      val base = TestApplicationConfig()
      val config = base.copy(openrouter = base.openrouter.copy(apiKey = base.openrouter.apiKey.copy(encryptionKey = "")))
      val encryptor = new OpenRouterApiKeyEncryptor(config)

      assertThrows[OpenRouterApiKeyEncryptionException] {
        encryptor.encrypt("sk-or-secret", OpenRouterApiKeyEncryptor.aad(1L, "v1"))
      }
    }
  }
}
