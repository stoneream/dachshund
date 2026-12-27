package io.github.stoneream.dachshund.config.openrouter

import pureconfig.ConfigReader

import scala.concurrent.duration.FiniteDuration

final case class OpenRouterConfig(
    apiBaseUrl: String,
    connectTimeout: FiniteDuration,
    requestTimeout: FiniteDuration,
    apiKey: OpenRouterApiKeyConfig
) derives ConfigReader

/**
 * @param encryptionKey 未設定の場合は空文字。スパム判定の設定を保存するときに設定済みかを確認する
 */
final case class OpenRouterApiKeyConfig(
    encryptionKey: String,
    encryptionKeyVersion: String
) derives ConfigReader
