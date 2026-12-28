package io.github.stoneream.dachshund.usecase.user_settings.webhook_apply

import io.github.stoneream.dachshund.model.WebhookProvider

final case class WebhookSettingApplyUseCaseOutput(
    provider: WebhookProvider
)
