package io.github.stoneream.dachshund.usecase.user_settings.webhook_apply

import io.github.stoneream.dachshund.auth.UserSessionContext
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime

final case class WebhookSettingApplyUseCaseInput(
    now: BusinessDateTime,
    user: UserSessionContext.NormalUser,
    webhookUrl: String
)
