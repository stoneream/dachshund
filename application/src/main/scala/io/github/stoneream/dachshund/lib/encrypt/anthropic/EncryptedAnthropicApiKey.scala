package io.github.stoneream.dachshund.lib.encrypt.anthropic

final case class EncryptedAnthropicApiKey(
    cipherText: Array[Byte],
    nonce: Array[Byte],
    tag: Array[Byte],
    algorithm: String,
    keyVersion: String
)
