package io.github.stoneream.dachshund.handler.user_settings.spam_check_apply

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply.{SpamCheckSettingApplyUseCaseException as UseCaseException, SpamCheckSettingApplyUseCaseOutput as UseCaseOutput}
import play.api.mvc.{Result, Results}

import com.google.inject.Singleton

@Singleton
class SpamCheckSettingApplyRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result = {
    val _ = output
    redirectToSettings("success" -> "スパム判定の設定を保存しました。")
  }

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.ApiKeyRequired =>
        redirectToSettings("error" -> "OpenRouter の API キーを入力してください。")
      case UseCaseException.InvalidApiKey =>
        redirectToSettings("error" -> "OpenRouter の API キーが無効です。")
      case UseCaseException.ApiKeyVerificationUnavailable(_) =>
        redirectToSettings("error" -> "OpenRouter の API キーを確認できませんでした。時間をおいて再度お試しください。")
      case UseCaseException.InvalidModel(_) =>
        redirectToSettings("error" -> "選択したモデルは利用できません。別のモデルを選んでください。")
      case UseCaseException.ModelListUnavailable(_) =>
        redirectToSettings("error" -> "OpenRouter のモデル一覧を取得できませんでした。時間をおいて再度お試しください。")
      case UseCaseException.EncryptionKeyNotConfigured(_) =>
        redirectToSettings("error" -> "API キーを保存するための設定が不足しているため、保存できませんでした。")
    }

  private def redirectToSettings(flash: (String, String)): Result =
    Results.SeeOther("/user-settings").flashing(flash)
}
