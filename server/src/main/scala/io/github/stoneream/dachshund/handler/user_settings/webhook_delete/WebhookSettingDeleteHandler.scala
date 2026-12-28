package io.github.stoneream.dachshund.handler.user_settings.webhook_delete

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.usecase.user_settings.webhook_delete.{WebhookSettingDeleteUseCase as UseCase, WebhookSettingDeleteUseCaseException as UseCaseException, WebhookSettingDeleteUseCaseInput as UseCaseInput, WebhookSettingDeleteUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class WebhookSettingDeleteHandler @Inject() (
    override val useCase: UseCase,
    webhookSettingDeleteRenderer: WebhookSettingDeleteRenderer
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
    webhookSettingDeleteRenderer
}
