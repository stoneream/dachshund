package io.github.stoneream.dachshund.service.claude

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.{AnthropicServiceException, NotFoundException, PermissionDeniedException, RateLimitException, UnauthorizedException}
import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext

import java.time.Duration
import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NonFatal

/**
 * Anthropic の Claude API を、ユーザーが登録した API キーで呼び出す
 */
@Singleton
class ClaudeApiClient @Inject() (
    applicationConfig: ApplicationConfig,
    ioDispatcher: IoDispatcher
) extends TraceLogger {
  private given ExecutionContext = ioDispatcher
  private val config = applicationConfig.anthropic

  /**
   * API キーが有効で、指定したモデルを使えるかを確認する
   *
   * メッセージは送らず、モデル情報の取得(GET /v1/models/{model_id})で確認する。
   */
  def verifyApiKey(apiKey: String, modelCode: String)(using LoggingContext): Future[Unit] =
    Future {
      val client = AnthropicOkHttpClient
        .builder()
        .apiKey(apiKey)
        .baseUrl(config.apiBaseUrl)
        .timeout(Duration.ofMillis(config.requestTimeout.toMillis))
        // 設定画面の保存中にユーザーを待たせないよう、失敗したら再試行せずに結果を返す
        .maxRetries(0)
        .build()
      try {
        client.models().retrieve(modelCode)
        info("Claude API で API キーとモデルを確認しました", kv("claude.modelCode", modelCode))
      } finally client.close()
    }.recoverWith { case NonFatal(exception) =>
      Future.failed(classify(exception))
    }

  private def classify(exception: Throwable): ClaudeApiClientException =
    exception match {
      case _: UnauthorizedException | _: PermissionDeniedException => ClaudeApiClientException.InvalidApiKey
      case _: NotFoundException => ClaudeApiClientException.ModelNotAvailable
      case _: RateLimitException => ClaudeApiClientException.RateLimited
      case serviceException: AnthropicServiceException => ClaudeApiClientException.HttpError(serviceException.statusCode())
      case other => ClaudeApiClientException.Unavailable(other)
    }
}
