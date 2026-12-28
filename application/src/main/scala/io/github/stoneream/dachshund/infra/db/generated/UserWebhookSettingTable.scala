package io.github.stoneream.dachshund.infra.db.generated

import scalikejdbc.WrappedResultSet

object UserWebhookSettingTable {
  val Name = "user_webhook_setting"

  object Columns {
    val Id = "id"
    val UserId = "user_id"
    val Provider = "provider"
    val WebhookUrlCipher = "webhook_url_cipher"
    val WebhookUrlNonce = "webhook_url_nonce"
    val WebhookUrlTag = "webhook_url_tag"
    val EncryptionAlgorithm = "encryption_algorithm"
    val EncryptionKeyVersion = "encryption_key_version"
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
      Provider,
      WebhookUrlCipher,
      WebhookUrlNonce,
      WebhookUrlTag,
      EncryptionAlgorithm,
      EncryptionKeyVersion,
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

  def map(rs: WrappedResultSet): UserWebhookSettingDbRow =
    UserWebhookSettingDbRow(
      id = rs.long(Columns.Id),
      userId = rs.long(Columns.UserId),
      provider = rs.string(Columns.Provider),
      webhookUrlCipher = rs.bytes(Columns.WebhookUrlCipher),
      webhookUrlNonce = rs.bytes(Columns.WebhookUrlNonce),
      webhookUrlTag = rs.bytes(Columns.WebhookUrlTag),
      encryptionAlgorithm = rs.string(Columns.EncryptionAlgorithm),
      encryptionKeyVersion = rs.string(Columns.EncryptionKeyVersion),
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
