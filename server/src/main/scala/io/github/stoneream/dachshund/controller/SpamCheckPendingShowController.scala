package io.github.stoneream.dachshund.controller

import io.github.stoneream.dachshund.action.TraceAction
import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.controller.lib.ControllerBaseImpl
import io.github.stoneream.dachshund.handler.spam_check.pending.show.SpamCheckPendingShowHandler
import play.api.mvc.*
import play.filters.csrf.CSRFAddToken

import com.google.inject.{Inject, Singleton}
import scala.concurrent.ExecutionContext

@Singleton
class SpamCheckPendingShowController @Inject() (
    cc: ControllerComponents,
    traceAction: TraceAction,
    spamCheckPendingShowHandler: SpamCheckPendingShowHandler,
    addToken: CSRFAddToken
) extends AbstractController(cc)
    with ControllerBaseImpl {
  private given ExecutionContext = cc.executionContext

  def spamCheckPendingShow(): Action[AnyContent] = addToken {
    traceAction.async { implicit request: TraceRequest[AnyContent] =>
      handle(spamCheckPendingShowHandler)(request)
    }
  }
}
