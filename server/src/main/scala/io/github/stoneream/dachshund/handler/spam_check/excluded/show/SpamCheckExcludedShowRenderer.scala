package io.github.stoneream.dachshund.handler.spam_check.excluded.show

import io.github.stoneream.dachshund.handler.lib.{HtmlRendererBase, PageMeta}
import io.github.stoneream.dachshund.usecase.spam_check.excluded.show.{SpamCheckExcludedShowUseCaseException as UseCaseException, SpamCheckExcludedShowUseCaseOutput as UseCaseOutput}
import play.api.mvc.{RequestHeader, Result}

object SpamCheckExcludedShowRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result =
    throw new UnsupportedOperationException("SpamCheckExcludedShowRenderer requires RequestHeader")

  override def success(output: UseCaseOutput, request: RequestHeader): Result = {
    given RequestHeader = request

    render(PageMeta(title = "Excluded releases | Dachshund"))(
      views.html.spam_check.excluded(output)
    )
  }

  override def failure(exception: UseCaseException): Result = throw exception
}
