package io.github.stoneream.dachshund.infra.db.ex

import io.github.stoneream.dachshund.infra.db.generated.UserSpamCheckSettingDbRow

object UserSpamCheckSettingDbRowSyntax {

  extension (source: UserSpamCheckSettingSource) {
    def toUserSpamCheckSettingDbRow: UserSpamCheckSettingDbRow = {
      import DbRowValues.*

      UserSpamCheckSettingDbRow(
        id = source.id,
        userId = source.userId,
        openrouterApiKeyCipher = source.openrouterApiKeyCipher,
        openrouterApiKeyNonce = source.openrouterApiKeyNonce,
        openrouterApiKeyTag = source.openrouterApiKeyTag,
        encryptionAlgorithm = source.encryptionAlgorithm,
        encryptionKeyVersion = source.encryptionKeyVersion,
        modelCode = source.modelCode,
        createdAt = source.createdAt.dbDateTime,
        updatedAt = source.updatedAt.dbDateTime,
        deletedAt = source.deletedAt.dbDateTime,
        createdUser = source.createdUser.dbAuditUser,
        updatedUser = source.updatedUser.dbAuditUser,
        deletedUser = source.deletedUser.dbAuditUser,
        deleted = source.deleted,
        lockVersion = source.lockVersion
      )
    }
  }
}
