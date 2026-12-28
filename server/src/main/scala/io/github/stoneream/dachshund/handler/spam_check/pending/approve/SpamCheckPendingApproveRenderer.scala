package io.github.stoneream.dachshund.handler.spam_check.pending.approve

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.handler.spam_check.pending.SpamCheckPendingRequest.redirectToPending
import io.github.stoneream.dachshund.usecase.spam_check.pending.approve.{SpamCheckPendingApproveUseCaseException as UseCaseException, SpamCheckPendingApproveUseCaseOutput as UseCaseOutput}
import play.api.mvc.Result

import com.google.inject.Singleton

@Singleton
class SpamCheckPendingApproveRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result =
    if (output.playlistQueued) redirectToPending("success" -> "リリースを playlist に追加します。")
    else redirectToPending("success" -> "リリースを新着リリースに追加しました。playlist への自動追加が無効なため、playlist には追加しません。")

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.PendingReleaseNotFound =>
        redirectToPending("error" -> "対象のリリースは保留中ではありません。")
      case UseCaseException.Unexpected(cause) =>
        throw cause
    }
}
