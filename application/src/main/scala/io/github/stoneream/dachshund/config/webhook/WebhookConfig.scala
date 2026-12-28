package io.github.stoneream.dachshund.config.webhook

import pureconfig.ConfigReader

import scala.concurrent.duration.FiniteDuration

/**
 * @param appBaseUrl 通知に載せる画面の URL の起点。未設定の場合は空文字で、通知に URL を載せない
 */
final case class WebhookConfig(
    appBaseUrl: String,
    requestTimeout: FiniteDuration,
    url: WebhookUrlConfig
) derives ConfigReader

/**
 * @param encryptionKey 未設定の場合は空文字。webhook を登録するときに設定済みかを確認する
 */
final case class WebhookUrlConfig(
    encryptionKey: String,
    encryptionKeyVersion: String
) derives ConfigReader
