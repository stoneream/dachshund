package io.github.stoneream.dachshund.config

import io.github.stoneream.dachshund.config.auth.AuthConfig
import io.github.stoneream.dachshund.config.cookie.CookieConfig
import io.github.stoneream.dachshund.config.database.DatabaseConfig
import io.github.stoneream.dachshund.config.anthropic.AnthropicConfig
import io.github.stoneream.dachshund.config.spotify.SpotifyConfig
import io.github.stoneream.dachshund.config.reccobeats.ReccoBeatsConfig
import io.github.stoneream.dachshund.config.webhook.WebhookConfig
import pureconfig.ConfigReader

final case class ApplicationConfig(
    db: DatabaseConfig,
    auth: AuthConfig,
    cookie: CookieConfig,
    spotify: SpotifyConfig,
    reccobeats: ReccoBeatsConfig,
    anthropic: AnthropicConfig,
    webhook: WebhookConfig
) derives ConfigReader
