package io.github.stoneream.dachshund.usecase.user_settings.show

import io.github.stoneream.dachshund.model.WebhookProvider
import io.github.stoneream.dachshund.service.application.spam_check_setting.SpamCheckModelOption

final case class UserSettingsShowUseCaseOutput(
    user: UserSettingsShowUseCaseOutput.ViewUser,
    newReleasePlaylistEnabled: Boolean,
    playlistName: String,
    spamCheck: UserSettingsShowUseCaseOutput.SpamCheckSetting,
    webhookProvider: Option[WebhookProvider],
    applicationVersion: String,
    successMessage: Option[String],
    errorMessage: Option[String]
)

object UserSettingsShowUseCaseOutput {
  final case class ViewUser(
      displayName: String
  )

  final case class SpamCheckSetting(
      apiKeyRegistered: Boolean,
      selectedModelCode: String,
      modelOptions: Seq[SpamCheckModelOption]
  )
}
