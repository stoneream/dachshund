package io.github.stoneream.dachshund.handler.user_settings.spam_check_delete

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_delete.{SpamCheckSettingDeleteUseCaseException as UseCaseException, SpamCheckSettingDeleteUseCaseOutput as UseCaseOutput}
import play.api.mvc.{Result, Results}

import com.google.inject.Singleton

@Singleton
class SpamCheckSettingDeleteRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result = {
    val _ = output
    Results.SeeOther("/user-settings").flashing("success" -> "スパム判定の API キーを削除しました。")
  }

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.Unexpected(_) =>
        Results.SeeOther("/user-settings").flashing("error" -> "スパム判定の API キーを削除できませんでした。")
    }
}
