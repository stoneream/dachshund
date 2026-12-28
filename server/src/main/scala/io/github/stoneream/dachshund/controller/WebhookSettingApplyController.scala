package io.github.stoneream.dachshund.controller

import io.github.stoneream.dachshund.action.TraceAction
import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.controller.lib.ControllerBaseImpl
import io.github.stoneream.dachshund.handler.user_settings.webhook_apply.WebhookSettingApplyHandler
import play.api.mvc.*

import com.google.inject.{Inject, Singleton}
import scala.concurrent.ExecutionContext

@Singleton
class WebhookSettingApplyController @Inject() (
    cc: ControllerComponents,
    traceAction: TraceAction,
    webhookSettingApplyHandler: WebhookSettingApplyHandler
) extends AbstractController(cc)
    with ControllerBaseImpl {
  private given ExecutionContext = cc.executionContext

  def webhookSettingApply(): Action[AnyContent] = traceAction.async { implicit request: TraceRequest[AnyContent] =>
    handle(webhookSettingApplyHandler)(request)
  }
}
