package io.github.stoneream.dachshund.service.application.spam_check_setting

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.lib.executor.Executors.DefaultExecutor
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.openrouter.OpenRouterClient
import io.github.stoneream.dachshund.service.openrouter.model.OpenRouterModel

import scala.concurrent.Future

/**
 * スパム判定に使えるモデルの選択肢を返す
 */
@Singleton
class SpamCheckModelCatalog @Inject() (
    openRouterClient: OpenRouterClient,
    defaultExecutor: DefaultExecutor
) {
  import SpamCheckModelCatalog.*

  /**
   * 構造化出力に対応したモデルを、名前の順に返す
   *
   * バッチ処理用の項目(末尾が `:batch`)は、通常の判定に使わないため含めない。
   */
  def selectableModels()(using LoggingContext): Future[Seq[SpamCheckModelOption]] =
    openRouterClient
      .listModels()
      .map { models =>
        models
          .filter(model => model.supportsStructuredOutputs && !model.code.endsWith(BatchSuffix))
          .map(toOption)
          .sortBy(option => (option.name.toLowerCase(java.util.Locale.ROOT), option.code))
      }(using defaultExecutor)

  private def toOption(model: OpenRouterModel): SpamCheckModelOption =
    SpamCheckModelOption(
      code = model.code,
      name = model.name,
      estimatedDailyMaxCostUsd =
        (model.promptPricePerToken * AssumedInputTokens + model.completionPricePerToken * AssumedOutputTokens) * DailyCheckLimit
    )
}

object SpamCheckModelCatalog {
  val DefaultModelCode: String = "anthropic/claude-opus-5.6"

  // 費用の目安に使う仮定の値。docs/discussion/新着リリースのスパム判定.md の「モデルと費用」と揃える
  val DailyCheckLimit: Int = 50
  val AssumedInputTokens: Int = 2000
  val AssumedOutputTokens: Int = 500

  private val BatchSuffix = ":batch"
}
