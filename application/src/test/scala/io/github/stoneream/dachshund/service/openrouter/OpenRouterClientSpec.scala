package io.github.stoneream.dachshund.service.openrouter

import com.sun.net.httpserver.HttpServer
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.openrouter.model.OpenRouterModel
import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.featurespec.AnyFeatureSpec

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.ExecutionContext
import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

class OpenRouterClientSpec extends AnyFeatureSpec with ScalaFutures {
  private given LoggingContext = LoggingContext("openrouter-client-spec")
  override implicit val patienceConfig: PatienceConfig = PatienceConfig(timeout = 5.seconds, interval = 10.millis)

  Feature("OpenRouter API クライアント") {
    Scenario("モデル一覧を単価と構造化出力への対応つきで返し、単価を解釈できない項目を除く") {
      val body =
        """{"data":[
          {"id":"anthropic/claude-opus-5.6","name":"Anthropic: Claude Opus 5.6","pricing":{"prompt":"0.000004","completion":"0.00002"},
           "supported_parameters":["max_tokens","structured_outputs"]},
          {"id":"vendor/plain-model","name":"Vendor: Plain","pricing":{"prompt":"0.0000001","completion":"0.0000005"},
           "supported_parameters":["max_tokens"]},
          {"id":"openrouter/auto","name":"Auto Router","pricing":{"prompt":"-1","completion":"-1"},"supported_parameters":["structured_outputs"]},
          {"id":"vendor/no-pricing","name":"No pricing"}
        ]}"""

      withServer(Map("/api/v1/models" -> (200 -> body))) { (client, requests) =>
        val models = client.listModels().futureValue

        assert(
          models == Seq(
            OpenRouterModel("anthropic/claude-opus-5.6", "Anthropic: Claude Opus 5.6", BigDecimal("0.000004"), BigDecimal("0.00002"), supportsStructuredOutputs = true),
            OpenRouterModel("vendor/plain-model", "Vendor: Plain", BigDecimal("0.0000001"), BigDecimal("0.0000005"), supportsStructuredOutputs = false)
          )
        )
        assert(requests.asScala.map(_.authorization) == Seq(None))
      }
    }

    Scenario("API キーの確認では Bearer で送信し、200 なら成功する") {
      withServer(Map("/api/v1/key" -> (200 -> """{"data":{}}"""))) { (client, requests) =>
        client.verifyApiKey("sk-or-valid").futureValue

        assert(requests.asScala.map(_.authorization) == Seq(Some("Bearer sk-or-valid")))
      }
    }

    Scenario("API キーの確認で 401 が返った場合は無効なキーとして失敗する") {
      withServer(Map("/api/v1/key" -> (401 -> """{"error":{"code":401}}"""))) { (client, _) =>
        assert(client.verifyApiKey("sk-or-invalid").failed.futureValue == OpenRouterClientException.InvalidApiKey)
      }
    }

    Scenario("rate limit とそれ以外の HTTP エラーを区別する") {
      withServer(Map("/api/v1/key" -> (429 -> "{}"), "/api/v1/models" -> (503 -> "{}"))) { (client, _) =>
        assert(client.verifyApiKey("sk-or-valid").failed.futureValue == OpenRouterClientException.RateLimited)
        assert(client.listModels().failed.futureValue == OpenRouterClientException.HttpError(503))
      }
    }

    Scenario("JSON として解釈できない応答は不正な応答として失敗する") {
      withServer(Map("/api/v1/models" -> (200 -> "not json"))) { (client, _) =>
        assert(client.listModels().failed.futureValue.isInstanceOf[OpenRouterClientException.InvalidResponse])
      }
    }
  }

  private case class CapturedRequest(path: String, authorization: Option[String])

  private def withServer(responses: Map[String, (Int, String)])(
      test: (OpenRouterClient, ConcurrentLinkedQueue[CapturedRequest]) => Unit
  ): Unit = {
    val requests = new ConcurrentLinkedQueue[CapturedRequest]()
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext(
      "/api/v1/",
      exchange => {
        val path = exchange.getRequestURI.getPath
        requests.add(CapturedRequest(path, Option(exchange.getRequestHeaders.getFirst("Authorization"))))
        val (status, body) = responses.getOrElse(path, 404 -> "{}")
        val bytes = body.getBytes(StandardCharsets.UTF_8)
        exchange.sendResponseHeaders(status, bytes.length)
        try exchange.getResponseBody.write(bytes)
        finally exchange.close()
      }
    )
    server.start()
    try {
      val base = TestApplicationConfig()
      val config = base.copy(openrouter = base.openrouter.copy(apiBaseUrl = s"http://127.0.0.1:${server.getAddress.getPort}/api/v1"))
      test(new OpenRouterClient(config, ioDispatcher), requests)
    } finally server.stop(0)
  }

  private object ioDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = ExecutionContext.global.execute(runnable)
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }
}
