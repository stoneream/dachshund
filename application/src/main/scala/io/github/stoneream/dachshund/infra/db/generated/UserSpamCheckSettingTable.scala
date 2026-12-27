package io.github.stoneream.dachshund.infra.db.generated

import scalikejdbc.WrappedResultSet

object UserSpamCheckSettingTable {
  val Name = "user_spam_check_setting"

  object Columns {
    val Id = "id"
    val UserId = "user_id"
    val OpenrouterApiKeyCipher = "openrouter_api_key_cipher"
    val OpenrouterApiKeyNonce = "openrouter_api_key_nonce"
    val OpenrouterApiKeyTag = "openrouter_api_key_tag"
    val EncryptionAlgorithm = "encryption_algorithm"
    val EncryptionKeyVersion = "encryption_key_version"
    val ModelCode = "model_code"
    val CreatedAt = "created_at"
    val UpdatedAt = "updated_at"
    val DeletedAt = "deleted_at"
    val CreatedUser = "created_user"
    val UpdatedUser = "updated_user"
    val DeletedUser = "deleted_user"
    val Deleted = "deleted"
    val LockVersion = "lock_version"

    val All: Seq[String] = Seq(
      Id,
      UserId,
      OpenrouterApiKeyCipher,
      OpenrouterApiKeyNonce,
      OpenrouterApiKeyTag,
      EncryptionAlgorithm,
      EncryptionKeyVersion,
      ModelCode,
      CreatedAt,
      UpdatedAt,
      DeletedAt,
      CreatedUser,
      UpdatedUser,
      DeletedUser,
      Deleted,
      LockVersion
    )
  }

  val InsertAuditColumnNames: Seq[String] = Seq(Columns.CreatedAt, Columns.CreatedUser)
  val UpdateAuditColumnNames: Seq[String] = Seq(Columns.UpdatedAt, Columns.UpdatedUser, Columns.LockVersion)
  val DeleteAuditColumnNames: Seq[String] = Seq(Columns.DeletedAt, Columns.DeletedUser, Columns.Deleted)

  def map(rs: WrappedResultSet): UserSpamCheckSettingDbRow =
    UserSpamCheckSettingDbRow(
      id = rs.long(Columns.Id),
      userId = rs.long(Columns.UserId),
      openrouterApiKeyCipher = rs.bytes(Columns.OpenrouterApiKeyCipher),
      openrouterApiKeyNonce = rs.bytes(Columns.OpenrouterApiKeyNonce),
      openrouterApiKeyTag = rs.bytes(Columns.OpenrouterApiKeyTag),
      encryptionAlgorithm = rs.string(Columns.EncryptionAlgorithm),
      encryptionKeyVersion = rs.string(Columns.EncryptionKeyVersion),
      modelCode = rs.string(Columns.ModelCode),
      createdAt = rs.localDateTime(Columns.CreatedAt),
      updatedAt = rs.localDateTime(Columns.UpdatedAt),
      deletedAt = rs.localDateTimeOpt(Columns.DeletedAt),
      createdUser = rs.string(Columns.CreatedUser),
      updatedUser = rs.string(Columns.UpdatedUser),
      deletedUser = rs.string(Columns.DeletedUser),
      deleted = rs.long(Columns.Deleted),
      lockVersion = rs.long(Columns.LockVersion)
    )
}
