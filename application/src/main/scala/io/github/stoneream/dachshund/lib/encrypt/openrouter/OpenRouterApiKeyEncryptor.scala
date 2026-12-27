package io.github.stoneream.dachshund.lib.encrypt.openrouter

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.config.ApplicationConfig

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.{GCMParameterSpec, SecretKeySpec}

/**
 * OpenRouter の API キーを AES-256-GCM で暗号化する
 *
 * 暗号鍵が未設定でも server と daemon を起動できるよう、鍵は最初の暗号化または復号の時点で読み込む。
 */
@Singleton
class OpenRouterApiKeyEncryptor @Inject() (
    applicationConfig: ApplicationConfig
) {
  private val algorithm = "AES-256-GCM"
  private val transformation = "AES/GCM/NoPadding"
  private val keyAlgorithm = "AES"
  private val keyBytes = 32
  private val nonceBytes = 12
  private val tagBytes = 16
  private val tagBits = tagBytes * 8
  private val secureRandom = new SecureRandom()
  private val config = applicationConfig.openrouter.apiKey

  def keyVersion: String = config.encryptionKeyVersion

  def encrypt(apiKey: String, aad: String): EncryptedOpenRouterApiKey = {
    val nonce = new Array[Byte](nonceBytes)
    secureRandom.nextBytes(nonce)

    val cipher = Cipher.getInstance(transformation)
    cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(tagBits, nonce))
    cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8))

    val encryptedWithTag = cipher.doFinal(apiKey.getBytes(StandardCharsets.UTF_8))
    EncryptedOpenRouterApiKey(
      cipherText = encryptedWithTag.take(encryptedWithTag.length - tagBytes),
      nonce = nonce,
      tag = encryptedWithTag.takeRight(tagBytes),
      algorithm = algorithm,
      keyVersion = config.encryptionKeyVersion
    )
  }

  def decrypt(encrypted: EncryptedOpenRouterApiKey, aad: String): String = {
    val cipher = Cipher.getInstance(transformation)
    cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(tagBits, encrypted.nonce))
    cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8))
    String(cipher.doFinal(encrypted.cipherText ++ encrypted.tag), StandardCharsets.UTF_8)
  }

  private lazy val keySpec: SecretKeySpec = {
    val encodedKey = config.encryptionKey.trim

    if (encodedKey.isEmpty) {
      throw new OpenRouterApiKeyEncryptionException("OpenRouter API キーの暗号化キーが設定されていません")
    }

    val decodedKey =
      try {
        Base64.getDecoder.decode(encodedKey)
      } catch {
        case e: IllegalArgumentException =>
          throw new OpenRouterApiKeyEncryptionException("OpenRouter API キーの暗号化キーは Base64 形式である必要があります", e)
      }

    if (decodedKey.length != keyBytes) {
      throw new OpenRouterApiKeyEncryptionException("OpenRouter API キーの暗号化キーは 32 バイトにデコードできる必要があります")
    }

    SecretKeySpec(decodedKey, keyAlgorithm)
  }
}

object OpenRouterApiKeyEncryptor {
  def aad(userId: Long, keyVersion: String): String =
    s"user_spam_check_setting:$userId:openrouter_api_key:$keyVersion"
}
