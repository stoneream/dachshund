package io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

/**
 * @param apiKey 入力がない場合は None。登録済みのキーを変えずにモデルだけを変更する
 */
final case class SpamCheckSettingApplyUseCaseInput(
    now: BusinessDateTime,
    user: UserSessionContext.NormalUser,
    apiKey: Option[String],
    modelCode: String
)
