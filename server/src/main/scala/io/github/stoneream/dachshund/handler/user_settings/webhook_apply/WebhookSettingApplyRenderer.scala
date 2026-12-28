package io.github.stoneream.dachshund.handler.user_settings.webhook_apply

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.usecase.user_settings.webhook_apply.{WebhookSettingApplyUseCaseException as UseCaseException, WebhookSettingApplyUseCaseOutput as UseCaseOutput}
import play.api.mvc.{Result, Results}

import com.google.inject.Singleton

@Singleton
class WebhookSettingApplyRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result =
    redirectToSettings("success" -> s"${output.provider.displayName} の webhook を登録し、テストメッセージを送信しました。")

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.UnsupportedUrl =>
        redirectToSettings("error" -> "Discord または Slack の webhook の URL を入力してください。")
      case UseCaseException.TestDeliveryFailed(_) =>
        redirectToSettings("error" -> "webhook にテストメッセージを送れなかったため、登録しませんでした。URL が正しいか確認してください。")
      case UseCaseException.EncryptionKeyNotConfigured(_) =>
        redirectToSettings("error" -> "webhook を保存するための設定が不足しているため、保存できませんでした。")
    }

  private def redirectToSettings(flash: (String, String)): Result =
    Results.SeeOther("/user-settings").flashing(flash)
}
