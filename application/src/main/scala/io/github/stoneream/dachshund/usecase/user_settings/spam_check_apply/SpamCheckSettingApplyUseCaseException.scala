package io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply

abstract sealed class SpamCheckSettingApplyUseCaseException(
    override val getMessage: String,
    cause: Throwable = null
) extends Exception(getMessage, cause)

object SpamCheckSettingApplyUseCaseException {
  case object ApiKeyRequired extends SpamCheckSettingApplyUseCaseException("OpenRouter API キーが入力されていません")

  case object InvalidApiKey extends SpamCheckSettingApplyUseCaseException("OpenRouter API キーが無効です")

  final case class ApiKeyVerificationUnavailable(causeException: Throwable)
      extends SpamCheckSettingApplyUseCaseException("OpenRouter API キーを確認できませんでした", causeException)

  final case class InvalidModel(modelCode: String) extends SpamCheckSettingApplyUseCaseException(s"選択できないモデルです: $modelCode")

  final case class ModelListUnavailable(causeException: Throwable)
      extends SpamCheckSettingApplyUseCaseException("OpenRouter のモデル一覧を取得できませんでした", causeException)

  final case class EncryptionKeyNotConfigured(causeException: Throwable)
      extends SpamCheckSettingApplyUseCaseException("OpenRouter API キーの暗号化キーが設定されていません", causeException)
}
