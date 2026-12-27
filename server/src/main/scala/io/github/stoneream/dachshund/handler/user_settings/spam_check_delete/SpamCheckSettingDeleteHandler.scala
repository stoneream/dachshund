package io.github.stoneream.dachshund.handler.user_settings.spam_check_delete

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_delete.{SpamCheckSettingDeleteUseCase as UseCase, SpamCheckSettingDeleteUseCaseException as UseCaseException, SpamCheckSettingDeleteUseCaseInput as UseCaseInput, SpamCheckSettingDeleteUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class SpamCheckSettingDeleteHandler @Inject() (
    override val useCase: UseCase,
    spamCheckSettingDeleteRenderer: SpamCheckSettingDeleteRenderer
) extends HandlerBase[
      TraceRequest[AnyContent],
      UseCaseInput,
      UseCaseOutput,
      UseCaseException,
      Result
    ] {
  override def authPolicy: HandlerAuthPolicy = HandlerAuthPolicy.LoginRequired

  def handle(request: TraceRequest[AnyContent]): Future[UseCaseInput] =
    Future.successful(UseCaseInput(user = loggedInUser(request)))

  override def renderer: HtmlRendererBase[UseCaseOutput, UseCaseException, Result] =
    spamCheckSettingDeleteRenderer
}
