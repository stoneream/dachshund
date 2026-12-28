package io.github.stoneream.dachshund.handler.spam_check.excluded.restore

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.handler.spam_check.SpamCheckReviewRequest
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.lib.executor.Executors.DefaultExecutor
import io.github.stoneream.dachshund.usecase.spam_check.excluded.restore.{SpamCheckExcludedRestoreUseCase as UseCase, SpamCheckExcludedRestoreUseCaseException as UseCaseException, SpamCheckExcludedRestoreUseCaseInput as UseCaseInput, SpamCheckExcludedRestoreUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class SpamCheckExcludedRestoreHandler @Inject() (
    override val useCase: UseCase,
    spamCheckExcludedRestoreRenderer: SpamCheckExcludedRestoreRenderer,
    dateTimeService: DateTimeService,
    defaultExecutor: DefaultExecutor
) extends HandlerBase[
      TraceRequest[AnyContent],
      UseCaseInput,
      UseCaseOutput,
      UseCaseException,
      Result
    ] {
  override def authPolicy: HandlerAuthPolicy = HandlerAuthPolicy.LoginRequired

  override def handle(request: TraceRequest[AnyContent]): Future[UseCaseInput] =
    validate("spam_check_id")(request.attrs.get(SpamCheckReviewRequest.SpamCheckId)) { value =>
      SpamCheckReviewRequest.parseSpamCheckId(requiredValue("spam_check_id")(value))
    }.map { spamCheckId =>
      UseCaseInput(now = dateTimeService.now(), user = loggedInUser(request), spamCheckId = spamCheckId)
    }(using defaultExecutor)

  override def renderer: HtmlRendererBase[UseCaseOutput, UseCaseException, Result] =
    spamCheckExcludedRestoreRenderer
}
