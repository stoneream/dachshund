package io.github.stoneream.dachshund.infra.db.generated

import java.time.LocalDateTime

final case class UserSpamCheckSettingDbRow(
    id: Long,
    userId: Long,
    openrouterApiKeyCipher: Array[Byte],
    openrouterApiKeyNonce: Array[Byte],
    openrouterApiKeyTag: Array[Byte],
    encryptionAlgorithm: String,
    encryptionKeyVersion: String,
    modelCode: String,
    createdAt: LocalDateTime,
    updatedAt: LocalDateTime,
    deletedAt: Option[LocalDateTime],
    createdUser: String,
    updatedUser: String,
    deletedUser: String,
    deleted: Long,
    lockVersion: Long
)
