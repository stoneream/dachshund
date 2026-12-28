package io.github.stoneream.dachshund.infra.db.generated

import java.time.LocalDateTime

final case class UserWebhookSettingDbRow(
    id: Long,
    userId: Long,
    provider: String,
    webhookUrlCipher: Array[Byte],
    webhookUrlNonce: Array[Byte],
    webhookUrlTag: Array[Byte],
    encryptionAlgorithm: String,
    encryptionKeyVersion: String,
    createdAt: LocalDateTime,
    updatedAt: LocalDateTime,
    deletedAt: Option[LocalDateTime],
    createdUser: String,
    updatedUser: String,
    deletedUser: String,
    deleted: Long,
    lockVersion: Long
)
