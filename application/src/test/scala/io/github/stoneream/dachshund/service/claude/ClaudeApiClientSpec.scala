package io.github.stoneream.dachshund.service.claude

import com.sun.net.httpserver.HttpServer
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.featurespec.AnyFeatureSpec

import java.net.{InetSocketAddress, ServerSocket}
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.ExecutionContext
import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

class ClaudeApiClientSpec extends AnyFeatureSpec with ScalaFutures {
  private given LoggingContext = LoggingContext("claude-api-client-spec")
  override implicit val patienceConfig: PatienceConfig = PatienceConfig(timeout = 10.seconds, interval = 10.millis)

  private val modelPath = "/v1/models/claude-opus-5-6"
  private val modelBody =
    """{"type":"model","id":"claude-opus-5-6","display_name":"Claude Opus 5.6","created_at":"2026-01-01T00:00:00Z"}"""

  private def errorBody(errorType: String): String =
    s"""{"type":"error","error":{"type":"$errorType","message":"test"}}"""

  Feature("Claude API クライアント") {
    Scenario("API キーの確認では、指定したモデルの情報を API キーつきで取得する") {
      withServer(Map(modelPath -> (200 -> modelBody))) { (client, requests) =>
        client.verifyApiKey("sk-ant-valid", "claude-opus-5-6").futureValue

        val captured = requests.asScala.toSeq
        assert(captured.map(_.path) == Seq(modelPath))
        assert(captured.map(_.credential) == Seq(Some("sk-ant-valid")))
        assert(captured.forall(_.anthropicVersion.nonEmpty))
      }
    }

    Scenario("401 と 403 は無効な API キーとして失敗する") {
      withServer(Map(modelPath -> (401 -> errorBody("authentication_error")))) { (client, _) =>
        assert(client.verifyApiKey("sk-ant-invalid", "claude-opus-5-6").failed.futureValue == ClaudeApiClientException.InvalidApiKey)
      }
      withServer(Map(modelPath -> (403 -> errorBody("permission_error")))) { (client, _) =>
        assert(client.verifyApiKey("sk-ant-forbidden", "claude-opus-5-6").failed.futureValue == ClaudeApiClientException.InvalidApiKey)
      }
    }

    Scenario("404 は、その API キーではモデルを使えないとして失敗する") {
      withServer(Map.empty) { (client, _) =>
        assert(client.verifyApiKey("sk-ant-valid", "claude-opus-5-6").failed.futureValue == ClaudeApiClientException.ModelNotAvailable)
      }
    }

    Scenario("rate limit とそれ以外の HTTP エラーを区別し、再試行しない") {
      withServer(Map(modelPath -> (429 -> errorBody("rate_limit_error")))) { (client, requests) =>
        assert(client.verifyApiKey("sk-ant-valid", "claude-opus-5-6").failed.futureValue == ClaudeApiClientException.RateLimited)
        assert(requests.size == 1)
      }
      withServer(Map(modelPath -> (500 -> errorBody("api_error")))) { (client, requests) =>
        assert(client.verifyApiKey("sk-ant-valid", "claude-opus-5-6").failed.futureValue == ClaudeApiClientException.HttpError(500))
        assert(requests.size == 1)
      }
    }

    Scenario("接続できない場合は、接続できなかったとして失敗する") {
      val closedPort = {
        val socket = new ServerSocket(0)
        try socket.getLocalPort
        finally socket.close()
      }
      val client = new ClaudeApiClient(configWithBaseUrl(s"http://127.0.0.1:$closedPort"), ioDispatcher)

      assert(client.verifyApiKey("sk-ant-valid", "claude-opus-5-6").failed.futureValue.isInstanceOf[ClaudeApiClientException.Unavailable])
    }
  }

  // SDK のバージョンによって、API キーは X-Api-Key か Authorization: Bearer のどちらかで送られる
  private case class CapturedRequest(path: String, credential: Option[String], anthropicVersion: Option[String])

  private def configWithBaseUrl(baseUrl: String) = {
    val base = TestApplicationConfig()
    base.copy(anthropic = base.anthropic.copy(apiBaseUrl = baseUrl))
  }

  private def withServer(responses: Map[String, (Int, String)])(
      test: (ClaudeApiClient, ConcurrentLinkedQueue[CapturedRequest]) => Unit
  ): Unit = {
    val requests = new ConcurrentLinkedQueue[CapturedRequest]()
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext(
      "/",
      exchange => {
        val path = exchange.getRequestURI.getPath
        val headers = exchange.getRequestHeaders
        val credential = Option(headers.getFirst("x-api-key")).orElse(Option(headers.getFirst("authorization")).map(_.stripPrefix("Bearer ")))
        requests.add(CapturedRequest(path, credential, Option(headers.getFirst("anthropic-version"))))
        val (status, body) = responses.getOrElse(path, 404 -> errorBody("not_found_error"))
        val bytes = body.getBytes(StandardCharsets.UTF_8)
        exchange.getResponseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.length)
        try exchange.getResponseBody.write(bytes)
        finally exchange.close()
      }
    )
    server.start()
    try test(new ClaudeApiClient(configWithBaseUrl(s"http://127.0.0.1:${server.getAddress.getPort}"), ioDispatcher), requests)
    finally server.stop(0)
  }

  private object ioDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = ExecutionContext.global.execute(runnable)
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }
}
