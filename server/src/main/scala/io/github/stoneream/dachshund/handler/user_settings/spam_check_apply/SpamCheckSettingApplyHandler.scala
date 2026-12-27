package io.github.stoneream.dachshund.handler.user_settings.spam_check_apply

import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.handler.lib.{HandlerAuthPolicy, HandlerBase, HtmlRendererBase}
import io.github.stoneream.dachshund.lib.datetime.DateTimeService
import io.github.stoneream.dachshund.usecase.user_settings.spam_check_apply.{SpamCheckSettingApplyUseCase as UseCase, SpamCheckSettingApplyUseCaseException as UseCaseException, SpamCheckSettingApplyUseCaseInput as UseCaseInput, SpamCheckSettingApplyUseCaseOutput as UseCaseOutput}
import play.api.mvc.{AnyContent, Result}

import com.google.inject.{Inject, Singleton}
import scala.concurrent.Future

@Singleton
class SpamCheckSettingApplyHandler @Inject() (
    override val useCase: UseCase,
    spamCheckSettingApplyRenderer: SpamCheckSettingApplyRenderer,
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
        apiKey = formValue(request, "openRouterApiKey").map(_.trim).filter(_.nonEmpty),
        modelCode = formValue(request, "spamCheckModelCode").map(_.trim).getOrElse("")
      )
    )

  override def renderer: HtmlRendererBase[UseCaseOutput, UseCaseException, Result] =
    spamCheckSettingApplyRenderer

  private def formValue(request: TraceRequest[AnyContent], name: String): Option[String] =
    request.body.asFormUrlEncoded.flatMap(_.get(name).flatMap(_.headOption))
}
