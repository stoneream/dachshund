package io.github.stoneream.dachshund.daemon.config

import pureconfig.ConfigReader
import pureconfig.error.CannotConvert

import scala.concurrent.duration.FiniteDuration

final case class UserReleaseSpamCheckJobConfig(
    override val setting: JobSetting,
    batchSize: Int,
    processingLease: FiniteDuration
) extends JobConfig

object UserReleaseSpamCheckJobConfig {
  private val Name: String = "user-release-spam-check"
  private val ConfigPath: String = "daemon.jobs.user-release-spam-check"

  private final case class RawUserReleaseSpamCheckJobConfig(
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

  given ConfigReader[UserReleaseSpamCheckJobConfig] =
    summon[ConfigReader[RawUserReleaseSpamCheckJobConfig]].emap(validate)

  private def validate(raw: RawUserReleaseSpamCheckJobConfig): Either[CannotConvert, UserReleaseSpamCheckJobConfig] =
    for {
      setting <- raw.settingConfig.toJobSetting(Name, ConfigPath)
      batchSize <- DaemonConfigValidation.positiveInt(s"$ConfigPath.batch-size", raw.batchSize)
      processingLease <- DaemonConfigValidation.positiveDuration(s"$ConfigPath.processing-lease", raw.processingLease)
    } yield UserReleaseSpamCheckJobConfig(
      setting = setting,
      batchSize = batchSize,
      processingLease = processingLease
    )
}
