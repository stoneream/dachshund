package io.github.stoneream.dachshund.lib.encrypt.webhook

final case class EncryptedWebhookUrl(
    cipherText: Array[Byte],
    nonce: Array[Byte],
    tag: Array[Byte],
    algorithm: String,
    keyVersion: String
)
