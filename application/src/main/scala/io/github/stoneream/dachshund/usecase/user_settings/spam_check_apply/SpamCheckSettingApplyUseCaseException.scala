package io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply

abstract sealed class SpamCheckSettingApplyUseCaseException(
    override val getMessage: String,
    cause: Throwable = null
) extends Exception(getMessage, cause)

object SpamCheckSettingApplyUseCaseException {
  case object ApiKeyRequired extends SpamCheckSettingApplyUseCaseException("Anthropic API キーが入力されていません")

  case object InvalidApiKey extends SpamCheckSettingApplyUseCaseException("Anthropic API キーが無効です")

  final case class ModelNotAvailable(modelCode: String) extends SpamCheckSettingApplyUseCaseException(s"この API キーではモデルを使えません: $modelCode")

  final case class ApiKeyVerificationUnavailable(causeException: Throwable)
      extends SpamCheckSettingApplyUseCaseException("Anthropic API キーを確認できませんでした", causeException)

  final case class InvalidModel(modelCode: String) extends SpamCheckSettingApplyUseCaseException(s"選択できないモデルです: $modelCode")

  final case class EncryptionKeyNotConfigured(causeException: Throwable)
      extends SpamCheckSettingApplyUseCaseException("Anthropic API キーの暗号化キーが設定されていません", causeException)
}
