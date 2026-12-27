package io.github.stoneream.dachshund.infra.db.reader.user_spam_check_setting

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.generated.{UserSpamCheckSettingDbRow, UserSpamCheckSettingTable}
import scalikejdbc.*

@Singleton
class UserSpamCheckSettingReader @Inject() () {
  def find(userId: Long)(using DBSession): Option[UserSpamCheckSettingDbRow] =
    sql"""
      select
        id,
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
      from
        user_spam_check_setting
      where
        user_id = {userId}
        and deleted = 0
      limit 1
    """
      .bindByName("userId" -> userId)
      .map(UserSpamCheckSettingTable.map)
      .single
      .apply()
}
