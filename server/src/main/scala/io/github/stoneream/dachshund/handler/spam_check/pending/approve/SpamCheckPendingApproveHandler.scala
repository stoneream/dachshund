package io.github.stoneream.dachshund.handler.spam_check.pending.approve

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.handler.spam_check.pending.SpamCheckPendingRequest
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.lib.executor.Executors.DefaultExecutor
import io.github.stoneream.dachshund.usecase.spam_check.pending.approve.{SpamCheckPendingApproveUseCase as UseCase, SpamCheckPendingApproveUseCaseException as UseCaseException, SpamCheckPendingApproveUseCaseInput as UseCaseInput, SpamCheckPendingApproveUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class SpamCheckPendingApproveHandler @Inject() (
    override val useCase: UseCase,
    spamCheckPendingApproveRenderer: SpamCheckPendingApproveRenderer,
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
    spamCheckPendingApproveRenderer
}
