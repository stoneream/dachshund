package io.github.stoneream.dachshund.controller

import io.github.stoneream.dachshund.action.TraceAction
import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.controller.lib.ControllerBaseImpl
import io.github.stoneream.dachshund.handler.user_settings.spam_check_apply.SpamCheckSettingApplyHandler
import play.api.mvc.*

import com.google.inject.{Inject, Singleton}
import scala.concurrent.ExecutionContext

@Singleton
class SpamCheckSettingApplyController @Inject() (
    cc: ControllerComponents,
    traceAction: TraceAction,
    spamCheckSettingApplyHandler: SpamCheckSettingApplyHandler
) extends AbstractController(cc)
    with ControllerBaseImpl {
  private given ExecutionContext = cc.executionContext

  def spamCheckSettingApply(): Action[AnyContent] = traceAction.async { implicit request: TraceRequest[AnyContent] =>
    handle(spamCheckSettingApplyHandler)(request)
  }
}
