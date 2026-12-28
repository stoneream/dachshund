package io.github.stoneream.dachshund.handler.spam_check.pending.exclude

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.handler.spam_check.SpamCheckReviewRequest.redirectToPending
import io.github.stoneream.dachshund.usecase.spam_check.pending.exclude.{SpamCheckPendingExcludeUseCaseException as UseCaseException, SpamCheckPendingExcludeUseCaseOutput as UseCaseOutput}
import play.api.mvc.Result

import com.google.inject.Singleton

@Singleton
class SpamCheckPendingExcludeRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result = {
    val _ = output
    redirectToPending("success" -> "リリースを除外しました。除外履歴画面で取り消せます。")
  }

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.PendingReleaseNotFound =>
        redirectToPending("error" -> "対象のリリースは保留中ではありません。")
      case UseCaseException.Unexpected(cause) =>
        throw cause
    }
}
