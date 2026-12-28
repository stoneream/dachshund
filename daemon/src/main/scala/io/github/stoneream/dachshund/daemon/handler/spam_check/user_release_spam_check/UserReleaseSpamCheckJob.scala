package io.github.stoneream.dachshund.daemon.handler.spam_check.user_release_spam_check

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.daemon.config.UserReleaseSpamCheckJobConfig
import io.github.stoneream.dachshund.daemon.job.model.Job
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import zio.Task

@Singleton
class UserReleaseSpamCheckJob @Inject() (
    handler: UserReleaseSpamCheckHandler,
    config: UserReleaseSpamCheckJobConfig
) extends Job {
  override val setting = config.setting

  override def dispatch()(using LoggingContext): Task[Unit] =
    handler.handle()
}
