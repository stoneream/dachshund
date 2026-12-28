package io.github.stoneream.dachshund.service.webhook

import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.WebhookProvider
import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import nl.altindag.log.LogCaptor
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.featurespec.AnyFeatureSpec
import sttp.client3.testing.SttpBackendStub
import sttp.client3.{Request, StringBody, SttpBackend}
import sttp.model.StatusCode

import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.{ExecutionContext, Future}
import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

class WebhookClientSpec extends AnyFeatureSpec with ScalaFutures {
  private given LoggingContext = LoggingContext("webhook-client-spec")
  override implicit val patienceConfig: PatienceConfig = PatienceConfig(timeout = 5.seconds, interval = 10.millis)

  private val discordUrl = "https://discord.com/api/webhooks/123/secret-token"

  private object directIoDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = runnable.run()
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }

  private final class StubbedWebhookClient(status: Int) extends WebhookClient(TestApplicationConfig(), directIoDispatcher) {
    val requests = new ConcurrentLinkedQueue[Request[?, ?]]()

    override protected def backend: SttpBackend[Future, Any] =
      SttpBackendStub.asynchronousFuture.whenAnyRequest.thenRespondF { request =>
        requests.add(request)
        Future.successful(sttp.client3.Response("", StatusCode(status)))
      }
  }

  Feature("webhook の送信") {
    Scenario("2xx の場合は成功とし、整形した JSON をリダイレクトに従わずに送る") {
      val client = new StubbedWebhookClient(204)

      client.send(WebhookProvider.Discord, discordUrl, "hello").futureValue

      val request = client.requests.asScala.toSeq.loneElement
      assert(request.uri.toString == discordUrl)
      assert(!request.options.followRedirects)
      assert(request.body.asInstanceOf[StringBody].s == """{"content":"hello","allowed_mentions":{"parse":[]}}""")
    }

    Scenario("応答の状態に応じて失敗の種類を分ける") {
      Seq(
        404 -> WebhookClientException.Rejected(404),
        302 -> WebhookClientException.Rejected(302),
        429 -> WebhookClientException.RateLimited(429),
        503 -> WebhookClientException.HttpError(503)
      ).foreach { case (status, expected) =>
        assert(new StubbedWebhookClient(status).send(WebhookProvider.Discord, discordUrl, "hello").failed.futureValue == expected)
      }
    }

    Scenario("許可していない URL には送らない") {
      val client = new StubbedWebhookClient(204)

      assert(client.send(WebhookProvider.Discord, "https://evil.example/api/webhooks/1/x", "hello").failed.futureValue == WebhookClientException.InvalidUrl)
      assert(client.send(WebhookProvider.Slack, discordUrl, "hello").failed.futureValue == WebhookClientException.InvalidUrl)
      assert(client.requests.isEmpty)
    }

    Scenario("ログに URL を出力しない") {
      // ログは呼び出したクラスの名前で出力される
      val logCaptor = LogCaptor.forClass(classOf[StubbedWebhookClient])
      logCaptor.disableConsoleOutput()
      try {
        new StubbedWebhookClient(404).send(WebhookProvider.Discord, discordUrl, "hello").failed.futureValue
        val logged = logCaptor.getLogEvents.asScala.toSeq.flatMap(event => event.getFormattedMessage +: event.getArguments.asScala.toSeq.map(_.toString))
        assert(logged.nonEmpty)
        assert(!logged.exists(_.contains("secret-token")))
      } finally logCaptor.close()
    }
  }

  extension [A](values: Seq[A]) {
    private def loneElement: A = {
      assert(values.size == 1)
      values.head
    }
  }
}
