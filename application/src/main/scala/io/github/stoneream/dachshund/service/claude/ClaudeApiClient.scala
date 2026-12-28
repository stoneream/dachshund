package io.github.stoneream.dachshund.service.claude

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.{AnthropicServiceException, NotFoundException, PermissionDeniedException, RateLimitException, UnauthorizedException}
import com.anthropic.models.messages.{JsonOutputFormat, Message, MessageCreateParams, OutputConfig, StopReason}
import io.circe.Decoder
import io.circe.generic.semiauto.deriveDecoder
import io.circe.parser.decode
import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.SpamCheckVerdict
import io.github.stoneream.dachshund.service.claude.model.{SpamCheckInput, SpamCheckJudgement}

import java.time.Duration
import scala.concurrent.{ExecutionContext, Future}
import scala.jdk.CollectionConverters.*
import scala.jdk.OptionConverters.*
import scala.util.control.NonFatal

/**
 * Anthropic の Claude API を、ユーザーが登録した API キーで呼び出す
 */
@Singleton
class ClaudeApiClient @Inject() (
    applicationConfig: ApplicationConfig,
    ioDispatcher: IoDispatcher
) extends TraceLogger {
  import ClaudeApiClient.*

  private given ExecutionContext = ioDispatcher
  private val config = applicationConfig.anthropic

  /**
   * API キーが有効で、指定したモデルを使えるかを確認する
   *
   * メッセージは送らず、モデル情報の取得(GET /v1/models/{model_id})で確認する。
   */
  def verifyApiKey(apiKey: String, modelCode: String)(using LoggingContext): Future[Unit] =
    withClient(apiKey) { client =>
      client.models().retrieve(modelCode)
      info("Claude API で API キーとモデルを確認しました", kv("claude.modelCode", modelCode))
    }

  /**
   * リリースが、フォローしているアーティスト本人のものかを判定する
   *
   * 出力は構造化出力で、判定、短い理由、詳細な理由の 3 項目に限定する。
   */
  def judgeSpam(apiKey: String, modelCode: String, input: SpamCheckInput)(using LoggingContext): Future[SpamCheckJudgement] =
    withClient(apiKey) { client =>
      val message = client.messages().create(spamCheckParams(modelCode, input))
      val judgement = toJudgement(message)
      info(
        "Claude API でスパム判定をしました",
        kv("claude.modelCode", judgement.modelCode),
        kv("claude.inputTokens", judgement.inputTokens),
        kv("claude.outputTokens", judgement.outputTokens)
      )
      judgement
    }

  private def withClient[A](apiKey: String)(request: AnthropicClient => A): Future[A] =
    Future {
      val client = AnthropicOkHttpClient
        .builder()
        .apiKey(apiKey)
        .baseUrl(config.apiBaseUrl)
        .timeout(Duration.ofMillis(config.requestTimeout.toMillis))
        // 失敗した場合の再試行は、呼び出し元のキューで制御する
        .maxRetries(0)
        .build()
      try request(client)
      finally client.close()
    }.recoverWith {
      case exception: ClaudeApiClientException => Future.failed(exception)
      case NonFatal(exception) => Future.failed(classify(exception))
    }

  private def spamCheckParams(modelCode: String, input: SpamCheckInput): MessageCreateParams =
    MessageCreateParams
      .builder()
      .model(modelCode)
      .maxTokens(SpamCheckMaxTokens)
      .system(SpamCheckPrompt.System)
      .addUserMessage(SpamCheckPrompt.userContent(input))
      .outputConfig(
        OutputConfig
          .builder()
          .effort(OutputConfig.Effort.MEDIUM)
          .format(
            JsonOutputFormat
              .builder()
              .schema(
                JsonOutputFormat.Schema
                  .builder()
                  .putAdditionalProperty("type", JsonValue.from("object"))
                  .putAdditionalProperty("properties", JsonValue.from(SpamCheckPrompt.OutputSchemaProperties))
                  .putAdditionalProperty("required", JsonValue.from(SpamCheckPrompt.OutputSchemaRequired))
                  .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                  .build()
              )
              .build()
          )
          .build()
      )
      .build()

  private def toJudgement(message: Message): SpamCheckJudgement = {
    message.stopReason().toScala match {
      case Some(StopReason.END_TURN) => ()
      case Some(StopReason.REFUSAL) => throw ClaudeApiClientException.Refused
      case Some(StopReason.SCHEMA_ENFORCEMENT_FAILED) => throw ClaudeApiClientException.SchemaEnforcementFailed
      case other => throw ClaudeApiClientException.IncompleteOutput(other.map(_.toString).getOrElse("none"))
    }

    // 構造化出力の JSON は最後のテキストブロックに入る
    val text = message.content().asScala.flatMap(_.text().toScala).lastOption.map(_.text()).getOrElse("")
    val output = decode[SpamCheckOutput](text).fold(error => throw ClaudeApiClientException.InvalidOutput(error), identity)
    val verdict = SpamCheckVerdict
      .fromDbValue(output.verdict)
      .getOrElse(throw ClaudeApiClientException.InvalidOutput(new IllegalArgumentException(s"判定の値が想定外です: ${output.verdict}")))

    SpamCheckJudgement(
      verdict = verdict,
      shortReason = output.short_reason.trim,
      detailReason = output.detail_reason.trim,
      modelCode = message.model().toString,
      inputTokens = message.usage().inputTokens(),
      outputTokens = message.usage().outputTokens()
    )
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

private object ClaudeApiClient {
  // 判定と理由に加えて、常に有効な思考の分も使うため余裕を持たせる
  val SpamCheckMaxTokens: Long = 8000L
}

private final case class SpamCheckOutput(
    verdict: String,
    short_reason: String,
    detail_reason: String
)

private object SpamCheckOutput {
  given Decoder[SpamCheckOutput] = deriveDecoder
}
