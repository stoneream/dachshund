package io.github.stoneream.dachshund.service.claude

import com.sun.net.httpserver.HttpServer
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.SpamCheckVerdict
import io.github.stoneream.dachshund.service.claude.model.SpamCheckInput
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

  private val messagesPath = "/v1/messages"

  private val spamCheckInput = SpamCheckInput(
    followedArtistName = "Followed Artist",
    release = SpamCheckInput.Release("New Release", "SINGLE", "2026-12-27", Some("Label"), None, Seq("Followed Artist", "Unknown Producer")),
    tracks = Seq(SpamCheckInput.Track(1, 1, "New Track", Seq("Unknown Producer"))),
    pastReleases = Seq(SpamCheckInput.Release("Old Release", "ALBUM", "2025-01-01", Some("Label"), None, Seq("Followed Artist")))
  )

  private def outputText(verdict: String): String =
    io.circe.Json
      .obj(
        "verdict" -> io.circe.Json.fromString(verdict),
        "short_reason" -> io.circe.Json.fromString(" 名義が過去と異なる "),
        "detail_reason" -> io.circe.Json.fromString("過去のリリースにない名義が含まれる")
      )
      .noSpaces

  private def messageBody(stopReason: String, text: String): String =
    io.circe.Json
      .obj(
        "id" -> io.circe.Json.fromString("msg_test"),
        "type" -> io.circe.Json.fromString("message"),
        "role" -> io.circe.Json.fromString("assistant"),
        "model" -> io.circe.Json.fromString("claude-opus-5-6"),
        "content" -> io.circe.Json.arr(io.circe.Json.obj("type" -> io.circe.Json.fromString("text"), "text" -> io.circe.Json.fromString(text))),
        "stop_reason" -> io.circe.Json.fromString(stopReason),
        "stop_sequence" -> io.circe.Json.Null,
        "usage" -> io.circe.Json.obj("input_tokens" -> io.circe.Json.fromInt(1200), "output_tokens" -> io.circe.Json.fromInt(300))
      )
      .noSpaces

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

    Scenario("スパム判定では、構造化出力を指定して送り、判定と理由とトークン数を返す") {
      withServer(Map(messagesPath -> (200 -> messageBody("end_turn", outputText("SPAM"))))) { (client, requests) =>
        val judgement = client.judgeSpam("sk-ant-valid", "claude-opus-5-6", spamCheckInput).futureValue

        assert(judgement.verdict == SpamCheckVerdict.Spam)
        assert(judgement.shortReason == "名義が過去と異なる")
        assert(judgement.detailReason == "過去のリリースにない名義が含まれる")
        assert(judgement.modelCode == "claude-opus-5-6")
        assert(judgement.inputTokens == 1200L)
        assert(judgement.outputTokens == 300L)

        val body = io.circe.parser.parse(requests.asScala.head.body).toOption.get
        val cursor = body.hcursor
        assert(cursor.get[String]("model").contains("claude-opus-5-6"))
        assert(body.noSpaces.contains("\"system\""))
        assert(cursor.downField("output_config").get[String]("effort").contains("medium"))
        val schema = cursor.downField("output_config").downField("format").downField("schema")
        assert(schema.downField("properties").downField("verdict").get[List[String]]("enum").contains(List("SPAM", "NOT_SPAM", "UNKNOWN")))
        assert(schema.get[Boolean]("additionalProperties").contains(false))
        assert(requests.asScala.head.body.contains("Unknown Producer"))
      }
    }

    Scenario("拒否、形式違反、途中終了、解釈できない出力を区別する") {
      val cases = Seq(
        messageBody("refusal", outputText("SPAM")) -> ClaudeApiClientException.Refused,
        messageBody("schema_enforcement_failed", outputText("SPAM")) -> ClaudeApiClientException.SchemaEnforcementFailed,
        messageBody("max_tokens", outputText("SPAM")) -> ClaudeApiClientException.IncompleteOutput("max_tokens")
      )
      cases.foreach { case (body, expected) =>
        withServer(Map(messagesPath -> (200 -> body))) { (client, _) =>
          assert(client.judgeSpam("sk-ant-valid", "claude-opus-5-6", spamCheckInput).failed.futureValue == expected)
        }
      }
      Seq("not json", outputText("MAYBE")).foreach { text =>
        withServer(Map(messagesPath -> (200 -> messageBody("end_turn", text)))) { (client, _) =>
          assert(client.judgeSpam("sk-ant-valid", "claude-opus-5-6", spamCheckInput).failed.futureValue.isInstanceOf[ClaudeApiClientException.InvalidOutput])
        }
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
  private case class CapturedRequest(path: String, credential: Option[String], anthropicVersion: Option[String], body: String)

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
        val requestBody = new String(exchange.getRequestBody.readAllBytes(), StandardCharsets.UTF_8)
        requests.add(CapturedRequest(path, credential, Option(headers.getFirst("anthropic-version")), requestBody))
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
