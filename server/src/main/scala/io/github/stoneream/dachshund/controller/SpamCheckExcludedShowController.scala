package io.github.stoneream.dachshund.controller

import io.github.stoneream.dachshund.action.TraceAction
import io.github.stoneream.dachshund.action.TraceAction.TraceRequest
import io.github.stoneream.dachshund.controller.lib.ControllerBaseImpl
import io.github.stoneream.dachshund.handler.spam_check.excluded.show.SpamCheckExcludedShowHandler
import play.api.mvc.*
import play.filters.csrf.CSRFAddToken

import com.google.inject.{Inject, Singleton}
import scala.concurrent.ExecutionContext

@Singleton
class SpamCheckExcludedShowController @Inject() (
    cc: ControllerComponents,
    traceAction: TraceAction,
    spamCheckExcludedShowHandler: SpamCheckExcludedShowHandler,
    addToken: CSRFAddToken
) extends AbstractController(cc)
    with ControllerBaseImpl {
  private given ExecutionContext = cc.executionContext

  def spamCheckExcludedShow(): Action[AnyContent] = addToken {
    traceAction.async { implicit request: TraceRequest[AnyContent] =>
      handle(spamCheckExcludedShowHandler)(request)
    }
  }
}
