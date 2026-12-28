package io.github.stoneream.dachshund.infra.db.writer

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.encrypt.webhook.EncryptedWebhookUrl
import io.github.stoneream.dachshund.model.WebhookProvider
import scalikejdbc.*

@Singleton
class UserWebhookSettingWriter @Inject() () {

  /**
   * ユーザーの webhook を作成し、既にある場合は置き換える
   */
  def upsert(
      userId: Long,
      provider: WebhookProvider,
      encrypted: EncryptedWebhookUrl,
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      insert into user_webhook_setting (
        user_id,
        provider,
        webhook_url_cipher,
        webhook_url_nonce,
        webhook_url_tag,
        encryption_algorithm,
        encryption_key_version,
        created_at,
        updated_at,
        created_user,
        updated_user
      ) values (
        {userId},
        {provider},
        {cipher},
        {nonce},
        {tag},
        {algorithm},
        {keyVersion},
        {now},
        {now},
        {auditUser},
        {auditUser}
      ) as new_setting
      on duplicate key update
        provider = new_setting.provider,
        webhook_url_cipher = new_setting.webhook_url_cipher,
        webhook_url_nonce = new_setting.webhook_url_nonce,
        webhook_url_tag = new_setting.webhook_url_tag,
        encryption_algorithm = new_setting.encryption_algorithm,
        encryption_key_version = new_setting.encryption_key_version,
        updated_at = new_setting.updated_at,
        updated_user = new_setting.updated_user,
        lock_version = user_webhook_setting.lock_version + 1
    """
      .bindByName(
        "userId" -> userId,
        "provider" -> provider.dbValue,
        "cipher" -> encrypted.cipherText,
        "nonce" -> encrypted.nonce,
        "tag" -> encrypted.tag,
        "algorithm" -> encrypted.algorithm,
        "keyVersion" -> encrypted.keyVersion,
        "now" -> now.toLocalDateTime,
        "auditUser" -> AuditUser.User(userId).dbValue
      )
      .update
      .apply()

  /**
   * URL の暗号文を残さないよう、論理削除ではなく行を削除する
   */
  def delete(userId: Long)(using DBSession): Int =
    sql"""
      delete from user_webhook_setting
      where
        user_id = {userId}
    """
      .bindByName("userId" -> userId)
      .update
      .apply()
}
