package io.github.stoneream.dachshund.infra.db.ex

import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

final case class UserSpamCheckSettingSource(
    id: Long = 0L,
    userId: Long,
    openrouterApiKeyCipher: Array[Byte],
    openrouterApiKeyNonce: Array[Byte],
    openrouterApiKeyTag: Array[Byte],
    encryptionAlgorithm: String,
    encryptionKeyVersion: String,
    modelCode: String,
    createdAt: BusinessDateTime,
    updatedAt: BusinessDateTime,
    deletedAt: Option[BusinessDateTime],
    createdUser: AuditUser,
    updatedUser: AuditUser,
    deletedUser: AuditUser,
    deleted: Long,
    lockVersion: Long
)
