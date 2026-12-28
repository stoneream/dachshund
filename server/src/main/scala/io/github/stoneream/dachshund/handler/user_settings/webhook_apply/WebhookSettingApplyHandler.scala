package io.github.stoneream.dachshund.handler.user_settings.webhook_apply

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.usecase.user_settings.webhook_apply.{WebhookSettingApplyUseCase as UseCase, WebhookSettingApplyUseCaseException as UseCaseException, WebhookSettingApplyUseCaseInput as UseCaseInput, WebhookSettingApplyUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class WebhookSettingApplyHandler @Inject() (
    override val useCase: UseCase,
    webhookSettingApplyRenderer: WebhookSettingApplyRenderer,
    dateTimeService: DateTimeService
) extends HandlerBase[
      TraceRequest[AnyContent],
      UseCaseInput,
      UseCaseOutput,
      UseCaseException,
      Result
    ] {
  override def authPolicy: HandlerAuthPolicy = HandlerAuthPolicy.LoginRequired

  def handle(request: TraceRequest[AnyContent]): Future[UseCaseInput] =
    Future.successful(
      UseCaseInput(
        now = dateTimeService.now(),
        user = loggedInUser(request),
        webhookUrl = request.body.asFormUrlEncoded.flatMap(_.get("webhookUrl").flatMap(_.headOption)).map(_.trim).getOrElse("")
      )
    )

  override def renderer: HtmlRendererBase[UseCaseOutput, UseCaseException, Result] =
    webhookSettingApplyRenderer
}
