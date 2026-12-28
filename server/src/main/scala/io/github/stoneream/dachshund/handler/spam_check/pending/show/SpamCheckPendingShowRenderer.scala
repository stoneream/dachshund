package io.github.stoneream.dachshund.handler.spam_check.pending.show

import io.github.stoneream.dachshund.handler.lib.{HtmlRendererBase, PageMeta}
import io.github.stoneream.dachshund.usecase.spam_check.pending.show.{SpamCheckPendingShowUseCaseException as UseCaseException, SpamCheckPendingShowUseCaseOutput as UseCaseOutput}
import play.api.mvc.{RequestHeader, Result}

object SpamCheckPendingShowRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result =
    throw new UnsupportedOperationException("SpamCheckPendingShowRenderer requires RequestHeader")

  override def success(output: UseCaseOutput, request: RequestHeader): Result = {
    given RequestHeader = request

    render(PageMeta(title = "Pending releases | Dachshund"))(
      views.html.spam_check.pending(output)
    )
  }

  override def failure(exception: UseCaseException): Result = throw exception
}
