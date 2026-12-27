package io.github.stoneream.dachshund.controller

import io.github.stoneream.dachshund.action.TraceAction
import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.controller.lib.ControllerBaseImpl
import io.github.stoneream.dachshund.handler.user_settings.spam_check_delete.SpamCheckSettingDeleteHandler
import play.api.mvc.*

import com.google.inject.{Inject, Singleton}
import scala.concurrent.ExecutionContext

@Singleton
class SpamCheckSettingDeleteController @Inject() (
    cc: ControllerComponents,
    traceAction: TraceAction,
    spamCheckSettingDeleteHandler: SpamCheckSettingDeleteHandler
) extends AbstractController(cc)
    with ControllerBaseImpl {
  private given ExecutionContext = cc.executionContext

  def spamCheckSettingDelete(): Action[AnyContent] = traceAction.async { implicit request: TraceRequest[AnyContent] =>
    handle(spamCheckSettingDeleteHandler)(request)
  }
}
