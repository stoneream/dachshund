package io.github.stoneream.dachshund.infra.db.writer

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.generated.UserSpamCheckSettingDbRow
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import scalikejdbc.*

@Singleton
class UserSpamCheckSettingWriter @Inject() () {

  /**
   * ユーザーの設定を作成し、既にある場合は API キーとモデルを置き換える
   */
  def upsert(row: UserSpamCheckSettingDbRow)(using DBSession): Int =
    sql"""
      insert into user_spam_check_setting (
        user_id,
        openrouter_api_key_cipher,
        openrouter_api_key_nonce,
        openrouter_api_key_tag,
        encryption_algorithm,
        encryption_key_version,
        model_code,
        created_at,
        updated_at,
        deleted_at,
        created_user,
        updated_user,
        deleted_user,
        deleted,
        lock_version
      ) values (
        {userId},
        {openrouterApiKeyCipher},
        {openrouterApiKeyNonce},
        {openrouterApiKeyTag},
        {encryptionAlgorithm},
        {encryptionKeyVersion},
        {modelCode},
        {createdAt},
        {updatedAt},
        {deletedAt},
        {createdUser},
        {updatedUser},
        {deletedUser},
        {deleted},
        {lockVersion}
      ) as new_setting
      on duplicate key update
        openrouter_api_key_cipher = new_setting.openrouter_api_key_cipher,
        openrouter_api_key_nonce = new_setting.openrouter_api_key_nonce,
        openrouter_api_key_tag = new_setting.openrouter_api_key_tag,
        encryption_algorithm = new_setting.encryption_algorithm,
        encryption_key_version = new_setting.encryption_key_version,
        model_code = new_setting.model_code,
        updated_at = new_setting.updated_at,
        updated_user = new_setting.updated_user,
        lock_version = user_spam_check_setting.lock_version + 1
    """
      .bindByName(
        "userId" -> row.userId,
        "openrouterApiKeyCipher" -> row.openrouterApiKeyCipher,
        "openrouterApiKeyNonce" -> row.openrouterApiKeyNonce,
        "openrouterApiKeyTag" -> row.openrouterApiKeyTag,
        "encryptionAlgorithm" -> row.encryptionAlgorithm,
        "encryptionKeyVersion" -> row.encryptionKeyVersion,
        "modelCode" -> row.modelCode,
        "createdAt" -> row.createdAt,
        "updatedAt" -> row.updatedAt,
        "deletedAt" -> row.deletedAt,
        "createdUser" -> row.createdUser,
        "updatedUser" -> row.updatedUser,
        "deletedUser" -> row.deletedUser,
        "deleted" -> row.deleted,
        "lockVersion" -> row.lockVersion
      )
      .update
      .apply()

  def updateModelCode(
      userId: Long,
      modelCode: String,
      updatedAt: BusinessDateTime,
      updatedUser: AuditUser
  )(using DBSession): Int =
    sql"""
      update user_spam_check_setting
      set
        model_code = {modelCode},
        updated_at = {updatedAt},
        updated_user = {updatedUser},
        lock_version = lock_version + 1
      where
        user_id = {userId}
        and deleted = 0
    """
      .bindByName(
        "userId" -> userId,
        "modelCode" -> modelCode,
        "updatedAt" -> updatedAt.toLocalDateTime,
        "updatedUser" -> updatedUser.dbValue
      )
      .update
      .apply()

  /**
   * API キーの暗号文を残さないよう、論理削除ではなく行を削除する
   */
  def delete(userId: Long)(using DBSession): Int =
    sql"""
      delete from user_spam_check_setting
      where
        user_id = {userId}
    """
      .bindByName("userId" -> userId)
      .update
      .apply()
}
