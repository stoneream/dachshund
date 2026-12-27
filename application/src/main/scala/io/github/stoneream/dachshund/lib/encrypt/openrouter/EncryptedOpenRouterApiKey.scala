package io.github.stoneream.dachshund.lib.encrypt.openrouter

final case class EncryptedOpenRouterApiKey(
    cipherText: Array[Byte],
    nonce: Array[Byte],
    tag: Array[Byte],
    algorithm: String,
    keyVersion: String
)
