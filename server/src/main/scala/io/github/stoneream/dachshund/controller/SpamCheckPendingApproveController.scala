package io.github.stoneream.dachshund.controller

import io.github.stoneream.dachshund.action.TraceAction
import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.controller.lib.ControllerBaseImpl
import io.github.stoneream.dachshund.handler.spam_check.pending.SpamCheckPendingRequest
import io.github.stoneream.dachshund.handler.spam_check.pending.approve.SpamCheckPendingApproveHandler
import play.api.mvc.*

import com.google.inject.{Inject, Singleton}
import scala.concurrent.ExecutionContext

@Singleton
class SpamCheckPendingApproveController @Inject() (
    cc: ControllerComponents,
    traceAction: TraceAction,
    spamCheckPendingApproveHandler: SpamCheckPendingApproveHandler
) extends AbstractController(cc)
    with ControllerBaseImpl {
  private given ExecutionContext = cc.executionContext

  def spamCheckPendingApprove(spamCheckId: String): Action[AnyContent] = traceAction.async { implicit request: TraceRequest[AnyContent] =>
    val pendingRequest = request.copy(request = request.request.addAttr(SpamCheckPendingRequest.SpamCheckId, spamCheckId))
    handle(spamCheckPendingApproveHandler)(pendingRequest)
  }
}
