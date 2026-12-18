package io.github.stoneream.dachshund.service.spotify.client.api.spotify_followed_artist

import com.sun.net.httpserver.HttpServer
import io.github.stoneream.dachshund.config.spotify.SpotifyRequestPolicyConfig
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.service.spotify.client.lib.{SpotifyRequestExecutor, SpotifyRequestThrottler}
import io.github.stoneream.dachshund.test.lib.config.TestApplicationConfig
import org.scalatest.concurrent.ScalaFutures
import org.scalatest.featurespec.AnyFeatureSpec

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.ExecutionContext
import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

class SpotifyFollowedArtistsApiSpec extends AnyFeatureSpec with ScalaFutures {
  private given LoggingContext = LoggingContext("spotify-followed-artists-api-spec")
  override implicit val patienceConfig: PatienceConfig = PatienceConfig(timeout = 5.seconds, interval = 10.millis)

  private val artistId = "0TnOYISbd1XYRBk9myaseg"

  Feature("Spotify フォロー中アーティスト API の SDK 境界") {
    Scenario("Get Followed Artists の応答をフォロー中アーティストへ変換し、次ページの cursor を返す") {
      val body =
        s"""{"artists":{"href":"https://api.spotify.com/v1/me/following?type=artist&limit=1","limit":1,"total":2,
          "next":"https://api.spotify.com/v1/me/following?type=artist&after=$artistId&limit=1",
          "cursors":{"after":"$artistId"},
          "items":[{"id":"$artistId","name":"Artist A","type":"artist","uri":"spotify:artist:$artistId",
            "href":"https://api.spotify.com/v1/artists/$artistId","external_urls":{"spotify":"https://open.spotify.com/artist/$artistId"},
            "images":[{"url":"https://i.scdn.co/image/a","height":640,"width":640}],
            "genres":["j-pop"],"followers":{"href":null,"total":1234},"popularity":56}]}}"""

      withServer(body) { (api, requests) =>
        val page = api.getFollowedArtists("user-token", afterCursor = Some("before-cursor"), limit = 1).futureValue

        assert(page.nextAfterCursor.contains(artistId))
        assert(page.artists.size == 1)
        val artist = page.artists.head
        assert(artist.spotifyArtistCode == artistId)
        assert(artist.artistName == "Artist A")
        assert(artist.spotifyUrl == s"https://open.spotify.com/artist/$artistId")
        assert(artist.primaryImageUrl == "https://i.scdn.co/image/a")
        assert(artist.genresJson.contains("""["j-pop"]"""))
        assert(artist.followersTotal.contains(1234L))
        assert(artist.popularity.contains(56))

        val request = requests.asScala.head
        assert(request.path == "/v1/me/following")
        assert(request.query.exists(_.split("&").toSet == Set("type=ARTIST", "limit=1", "after=before-cursor")))
        assert(request.authorization == "Bearer user-token")
      }
    }

    Scenario("最終ページでは次ページの cursor を返さない") {
      withServer("""{"artists":{"limit":1,"total":0,"next":null,"cursors":{"after":null},"items":[]}}""") { (api, _) =>
        val page = api.getFollowedArtists("user-token", afterCursor = None, limit = 1).futureValue
        assert(page.artists.isEmpty)
        assert(page.nextAfterCursor.isEmpty)
      }
    }
  }

  private case class CapturedRequest(path: String, query: Option[String], authorization: String)

  private def withServer(body: String)(test: (SpotifyFollowedArtistsApi, ConcurrentLinkedQueue[CapturedRequest]) => Unit): Unit = {
    val requests = new ConcurrentLinkedQueue[CapturedRequest]()
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext(
      "/v1/",
      exchange => {
        requests.add(
          CapturedRequest(exchange.getRequestURI.getPath, Option(exchange.getRequestURI.getRawQuery), exchange.getRequestHeaders.getFirst("Authorization"))
        )
        val bytes = body.getBytes(StandardCharsets.UTF_8)
        exchange.sendResponseHeaders(200, bytes.length)
        try exchange.getResponseBody.write(bytes)
        finally exchange.close()
      }
    )
    server.start()
    try {
      val base = TestApplicationConfig()
      val config = base.copy(spotify =
        base.spotify.copy(client =
          base.spotify.client.copy(
            apiBaseUrl = s"http://127.0.0.1:${server.getAddress.getPort}/v1",
            requestPolicy = SpotifyRequestPolicyConfig(Duration.Zero, 30.seconds)
          )
        )
      )
      val executor = new SpotifyRequestExecutor(config, ioDispatcher, new SpotifyRequestThrottler(config))
      test(new SpotifyFollowedArtistsApi(executor, ioDispatcher), requests)
    } finally server.stop(0)
  }

  private object ioDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = ExecutionContext.global.execute(runnable)
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }
}
