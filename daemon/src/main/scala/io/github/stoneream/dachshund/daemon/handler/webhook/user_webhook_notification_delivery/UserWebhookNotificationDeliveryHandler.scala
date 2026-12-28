package io.github.stoneream.dachshund.daemon.handler.webhook.user_webhook_notification_delivery

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.daemon.config.UserWebhookNotificationDeliveryJobConfig
import io.github.stoneream.dachshund.daemon.job.JobHandler
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.usecase.webhook.user_webhook_notification_delivery.{UserWebhookNotificationDeliveryUseCase as UseCase, UserWebhookNotificationDeliveryUseCaseInput as UseCaseInput}
import zio.{Task, ZIO}

@Singleton
class UserWebhookNotificationDeliveryHandler @Inject() (
    useCase: UseCase,
    dateTimeService: DateTimeService,
    config: UserWebhookNotificationDeliveryJobConfig
) extends JobHandler {
  override def handle()(using LoggingContext): Task[Unit] =
    ZIO
      .fromFuture(_ =>
        useCase.run(
          UseCaseInput(
            now = dateTimeService.now(),
            batchSize = config.batchSize,
            processingLease = config.processingLease
          )
        )
      )
      .unit
}
