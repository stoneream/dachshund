package io.github.stoneream.dachshund.config.anthropic

import pureconfig.ConfigReader

import scala.concurrent.duration.FiniteDuration

final case class AnthropicConfig(
    apiBaseUrl: String,
    requestTimeout: FiniteDuration,
    apiKey: AnthropicApiKeyConfig
) derives ConfigReader

/**
 * @param encryptionKey 未設定の場合は空文字。スパム判定の設定を保存するときに設定済みかを確認する
 */
final case class AnthropicApiKeyConfig(
    encryptionKey: String,
    encryptionKeyVersion: String
) derives ConfigReader
