package io.github.stoneream.dachshund.handler.spam_check.pending.exclude

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.handler.spam_check.pending.SpamCheckPendingRequest
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.lib.executor.Executors.DefaultExecutor
import io.github.stoneream.dachshund.usecase.spam_check.pending.exclude.{SpamCheckPendingExcludeUseCase as UseCase, SpamCheckPendingExcludeUseCaseException as UseCaseException, SpamCheckPendingExcludeUseCaseInput as UseCaseInput, SpamCheckPendingExcludeUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class SpamCheckPendingExcludeHandler @Inject() (
    override val useCase: UseCase,
    spamCheckPendingExcludeRenderer: SpamCheckPendingExcludeRenderer,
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
    validate("spam_check_id")(request.attrs.get(SpamCheckPendingRequest.SpamCheckId)) { value =>
      SpamCheckPendingRequest.parseSpamCheckId(requiredValue("spam_check_id")(value))
    }.map { spamCheckId =>
      UseCaseInput(now = dateTimeService.now(), user = loggedInUser(request), spamCheckId = spamCheckId)
    }(using defaultExecutor)

  override def renderer: HtmlRendererBase[UseCaseOutput, UseCaseException, Result] =
    spamCheckPendingExcludeRenderer
}
