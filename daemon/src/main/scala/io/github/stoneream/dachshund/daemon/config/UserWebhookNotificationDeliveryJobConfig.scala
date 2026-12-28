package io.github.stoneream.dachshund.daemon.config

import pureconfig.ConfigReader
import pureconfig.error.CannotConvert

import scala.concurrent.duration.FiniteDuration

final case class UserWebhookNotificationDeliveryJobConfig(
    override val setting: JobSetting,
    batchSize: Int,
    processingLease: FiniteDuration
) extends JobConfig

object UserWebhookNotificationDeliveryJobConfig {
  private val Name: String = "user-webhook-notification-delivery"
  private val ConfigPath: String = "daemon.jobs.user-webhook-notification-delivery"

  private final case class RawUserWebhookNotificationDeliveryJobConfig(
      enabled: Boolean,
      interval: FiniteDuration,
      timeout: FiniteDuration,
      retry: JobRetryPolicy,
      batchSize: Int,
      processingLease: FiniteDuration
  ) derives ConfigReader {
    def settingConfig: JobSettingConfig =
      JobSettingConfig(
        enabled = enabled,
        interval = interval,
        timeout = timeout,
        retry = retry
      )
  }

  given ConfigReader[UserWebhookNotificationDeliveryJobConfig] =
    summon[ConfigReader[RawUserWebhookNotificationDeliveryJobConfig]].emap(validate)

  private def validate(raw: RawUserWebhookNotificationDeliveryJobConfig): Either[CannotConvert, UserWebhookNotificationDeliveryJobConfig] =
    for {
      setting <- raw.settingConfig.toJobSetting(Name, ConfigPath)
      batchSize <- DaemonConfigValidation.positiveInt(s"$ConfigPath.batch-size", raw.batchSize)
      processingLease <- DaemonConfigValidation.positiveDuration(s"$ConfigPath.processing-lease", raw.processingLease)
    } yield UserWebhookNotificationDeliveryJobConfig(
      setting = setting,
      batchSize = batchSize,
      processingLease = processingLease
    )
}
