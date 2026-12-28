package io.github.stoneream.dachshund.handler.spam_check.excluded.restore

import io.github.stoneream.dachshund.handler.lib.HtmlRendererBase
import io.github.stoneream.dachshund.handler.spam_check.SpamCheckReviewRequest.redirectToExcluded
import io.github.stoneream.dachshund.usecase.spam_check.excluded.restore.{SpamCheckExcludedRestoreUseCaseException as UseCaseException, SpamCheckExcludedRestoreUseCaseOutput as UseCaseOutput}
import play.api.mvc.Result

import com.google.inject.Singleton

@Singleton
class SpamCheckExcludedRestoreRenderer extends HtmlRendererBase[UseCaseOutput, UseCaseException, Result] {
  override def success(output: UseCaseOutput): Result =
    if (output.playlistQueued) redirectToExcluded("success" -> "除外を取り消しました。リリースを playlist に追加します。")
    else redirectToExcluded("success" -> "除外を取り消し、リリースを新着リリースに追加しました。playlist への自動追加が無効なため、playlist には追加しません。")

  override def failure(exception: UseCaseException): Result =
    exception match {
      case UseCaseException.ExcludedReleaseNotFound =>
        redirectToExcluded("error" -> "対象のリリースは除外されていません。")
      case UseCaseException.Unexpected(cause) =>
        throw cause
    }
}
