package io.github.stoneream.dachshund.daemon.handler.spam_check.user_release_spam_check

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.daemon.config.UserReleaseSpamCheckJobConfig
import io.github.stoneream.dachshund.daemon.job.JobHandler
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.{UserReleaseSpamCheckUseCase as UseCase, UserReleaseSpamCheckUseCaseInput as UseCaseInput}
import zio.{Task, ZIO}

@Singleton
class UserReleaseSpamCheckHandler @Inject() (
    useCase: UseCase,
    dateTimeService: DateTimeService,
    config: UserReleaseSpamCheckJobConfig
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
