package io.github.stoneream.dachshund.usecase.user_settings.spam_check_delete

import io.github.stoneream.dachshund.auth.UserSessionContext

final case class SpamCheckSettingDeleteUseCaseInput(
    user: UserSessionContext.NormalUser
)
