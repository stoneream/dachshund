package io.github.stoneream.dachshund.handler.user_settings.webhook_delete

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.usecase.user_settings.webhook_delete.{WebhookSettingDeleteUseCaseException as UseCaseException, WebhookSettingDeleteUseCaseOutput as UseCaseOutput}
import play.api.mvc.{Result, Results}

import com.google.inject.Singleton

@Singleton
class WebhookSettingDeleteRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result = {
    val _ = output
    Results.SeeOther("/user-settings").flashing("success" -> "webhook を削除しました。")
  }

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.Unexpected(_) =>
        Results.SeeOther("/user-settings").flashing("error" -> "webhook を削除できませんでした。")
    }
}
