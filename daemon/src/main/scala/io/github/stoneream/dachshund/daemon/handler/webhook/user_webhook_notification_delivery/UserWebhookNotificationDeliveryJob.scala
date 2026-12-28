package io.github.stoneream.dachshund.daemon.handler.webhook.user_webhook_notification_delivery

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.daemon.config.UserWebhookNotificationDeliveryJobConfig
import io.github.stoneream.dachshund.daemon.job.model.Job
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import zio.Task

@Singleton
class UserWebhookNotificationDeliveryJob @Inject() (
    handler: UserWebhookNotificationDeliveryHandler,
    config: UserWebhookNotificationDeliveryJobConfig
) extends Job {
  override val setting = config.setting

  override def dispatch()(using LoggingContext): Task[Unit] =
    handler.handle()
}
