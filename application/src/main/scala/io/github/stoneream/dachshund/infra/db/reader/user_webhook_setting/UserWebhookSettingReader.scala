package io.github.stoneream.dachshund.infra.db.reader.user_webhook_setting

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.generated.{UserWebhookSettingDbRow, UserWebhookSettingTable}
import scalikejdbc.*

@Singleton
class UserWebhookSettingReader @Inject() () {
  def find(userId: Long)(using DBSession): Option[UserWebhookSettingDbRow] =
    sql"""
      select
        id,
        user_id,
        provider,
        webhook_url_cipher,
        webhook_url_nonce,
        webhook_url_tag,
        encryption_algorithm,
        encryption_key_version,
        created_at,
        updated_at,
        deleted_at,
        created_user,
        updated_user,
        deleted_user,
        deleted,
        lock_version
      from
        user_webhook_setting
      where
        user_id = {userId}
        and deleted = 0
      limit 1
    """
      .bindByName("userId" -> userId)
      .map(UserWebhookSettingTable.map)
      .single
      .apply()
}
