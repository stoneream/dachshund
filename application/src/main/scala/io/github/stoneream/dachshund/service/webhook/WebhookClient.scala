package io.github.stoneream.dachshund.service.webhook

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.WebhookProvider
import sttp.client3.{HttpClientFutureBackend, SttpBackend, SttpBackendOptions, UriContext, asStringAlways, basicRequest}

import scala.concurrent.{ExecutionContext, Future}
import scala.concurrent.duration.*
import scala.util.control.NonFatal

/**
 * Discord または Slack の webhook に通知を送る
 *
 * URL を知っていれば誰でも投稿できるため、URL はログと例外に含めない。
 * 許可した宛先以外へ送らないよう、リダイレクトには従わない。
 */
@Singleton
class WebhookClient @Inject() (
    applicationConfig: ApplicationConfig,
    ioDispatcher: IoDispatcher
) extends TraceLogger {
  private given ExecutionContext = ioDispatcher
  private val config = applicationConfig.webhook
  private lazy val defaultBackend = HttpClientFutureBackend(options = SttpBackendOptions.connectionTimeout(10.seconds))

  // テストで送信先を差し替えるために分けている
  protected def backend: SttpBackend[Future, Any] = defaultBackend

  def send(provider: WebhookProvider, url: String, text: String)(using LoggingContext): Future[Unit] =
    if (!WebhookUrl.providerOf(url).contains(provider)) {
      Future.failed(WebhookClientException.InvalidUrl)
    } else {
      basicRequest
        .post(uri"$url")
        .header("Content-Type", "application/json")
        .body(WebhookMessageFormatter.format(provider, text).noSpaces)
        .followRedirects(false)
        .readTimeout(config.requestTimeout)
        .response(asStringAlways)
        .send(backend)
        .recoverWith { case NonFatal(exception) =>
          Future.failed(WebhookClientException.Unavailable(exception.getClass.getName))
        }
        .map { response =>
          val status = response.code.code
          info("webhook の送信が完了しました", kv("webhook.provider", provider.dbValue), kv("statusCode", status))
          status match {
            case s if s >= 200 && s < 300 => ()
            case 429 => throw WebhookClientException.RateLimited(status)
            case s if s >= 500 => throw WebhookClientException.HttpError(status)
            case s => throw WebhookClientException.Rejected(s)
          }
        }
    }
}
