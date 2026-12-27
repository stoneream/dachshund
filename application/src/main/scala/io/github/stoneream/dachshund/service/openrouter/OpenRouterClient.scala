package io.github.stoneream.dachshund.service.openrouter

import com.google.inject.{Inject, Singleton}
import io.circe.Decoder
import io.circe.generic.semiauto.deriveDecoder
import io.circe.parser.decode
import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.openrouter.model.OpenRouterModel
import sttp.client3.{HttpClientFutureBackend, Response, SttpBackendOptions, UriContext, asStringAlways, basicRequest}

import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NonFatal

@Singleton
class OpenRouterClient @Inject() (
    applicationConfig: ApplicationConfig,
    ioDispatcher: IoDispatcher
) extends TraceLogger {
  import OpenRouterClient.*

  private given ExecutionContext = ioDispatcher
  private val config = applicationConfig.openrouter
  private val backend = HttpClientFutureBackend(options = SttpBackendOptions.connectionTimeout(config.connectTimeout))

  /**
   * OpenRouter で利用できるモデルの一覧を返す
   *
   * 単価を解釈できないモデルは含めない。
   */
  def listModels()(using LoggingContext): Future[Seq[OpenRouterModel]] =
    send("models", apiKey = None).map { response =>
      response.code.code match {
        case 200 =>
          decode[ModelsResponse](response.body)
            .fold(error => throw OpenRouterClientException.InvalidResponse(error), _.data.flatMap(_.toModel))
        case status => throw statusFailure(status)
      }
    }

  /**
   * API キーが有効かを確認する
   *
   * 無効な場合は [[OpenRouterClientException.InvalidApiKey]] で失敗する。
   */
  def verifyApiKey(apiKey: String)(using LoggingContext): Future[Unit] =
    send("key", apiKey = Some(apiKey)).map { response =>
      response.code.code match {
        case 200 => ()
        case status => throw statusFailure(status)
      }
    }

  private def send(path: String, apiKey: Option[String])(using LoggingContext): Future[Response[String]] = {
    val endpoint = s"${config.apiBaseUrl.stripSuffix("/")}/$path"
    val request = basicRequest
      .get(uri"$endpoint")
      .header("Accept", "application/json")
      .followRedirects(false)
      .readTimeout(config.requestTimeout)
      .response(asStringAlways)

    apiKey
      .fold(request)(key => request.auth.bearer(key))
      .send(backend)
      .map { response =>
        info("OpenRouter API リクエストが完了しました", kv("openrouter.path", path), kv("statusCode", response.code.code))
        response
      }
      .recoverWith { case NonFatal(exception) =>
        Future.failed(OpenRouterClientException.Network(exception))
      }
  }

  private def statusFailure(status: Int): OpenRouterClientException =
    status match {
      case 401 => OpenRouterClientException.InvalidApiKey
      case 429 => OpenRouterClientException.RateLimited
      case _ => OpenRouterClientException.HttpError(status)
    }
}

object OpenRouterClient {
  private val StructuredOutputsParameter = "structured_outputs"

  private final case class ModelsResponse(data: List[ModelEntry])
  private given Decoder[ModelsResponse] = deriveDecoder

  private final case class ModelPricing(prompt: String, completion: String)
  private given Decoder[ModelPricing] = deriveDecoder

  private final case class ModelEntry(
      id: String,
      name: Option[String],
      pricing: Option[ModelPricing],
      supported_parameters: Option[List[String]]
  ) {
    def toModel: Option[OpenRouterModel] =
      for {
        code <- Option(id).map(_.trim).filter(_.nonEmpty)
        modelPricing <- pricing
        promptPrice <- price(modelPricing.prompt)
        completionPrice <- price(modelPricing.completion)
      } yield OpenRouterModel(
        code = code,
        name = name.map(_.trim).filter(_.nonEmpty).getOrElse(code),
        promptPricePerToken = promptPrice,
        completionPricePerToken = completionPrice,
        supportsStructuredOutputs = supported_parameters.exists(_.contains(StructuredOutputsParameter))
      )

    // openrouter/auto のように、実際に使うモデルで単価が決まる項目は -1 を返すため、0 以上の値だけを単価として扱う
    private def price(value: String): Option[BigDecimal] =
      Option(value).flatMap(text => scala.util.Try(BigDecimal(text.trim)).toOption).filter(_ >= 0)
  }
  private given Decoder[ModelEntry] = deriveDecoder
}
