package io.github.stoneream.dachshund.usecase.user_settings.webhook_delete

import io.github.stoneream.dachshund.auth.UserSessionContext

final case class WebhookSettingDeleteUseCaseInput(
    user: UserSessionContext.NormalUser
)
