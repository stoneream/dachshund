package io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release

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

class SpotifyArtistReleasesApiSpec extends AnyFeatureSpec with ScalaFutures {
  private given LoggingContext = LoggingContext("spotify-artist-releases-api-spec")
  override implicit val patienceConfig: PatienceConfig = PatienceConfig(timeout = 5.seconds, interval = 10.millis)

  private val artistId = "0TnOYISbd1XYRBk9myaseg"
  private val releaseId = "4aawyAB9vmqN3uQ7FjRGTy"

  Feature("Spotify アーティストのリリース API の SDK 境界") {
    Scenario("Get Artist's Albums の応答をリリース概要へ変換し、次ページの offset を返す") {
      val body =
        s"""{"href":"https://api.spotify.com/v1/artists/$artistId/albums","limit":1,"offset":0,"total":2,
          "next":"https://api.spotify.com/v1/artists/$artistId/albums?offset=1&limit=1","previous":null,
          "items":[{"id":"$releaseId","name":"Release A","album_type":"single","album_group":"single","total_tracks":2,
            "uri":"spotify:album:$releaseId","href":"https://api.spotify.com/v1/albums/$releaseId",
            "external_urls":{"spotify":"https://open.spotify.com/album/$releaseId"},
            "images":[{"url":"https://i.scdn.co/image/a","height":640,"width":640}],
            "release_date":"2026-07-01","release_date_precision":"day","restrictions":{"reason":"market"},
            "artists":[{"id":"$artistId","name":"Artist A"}]},
            {"name":"No ID"}]}"""

      withServer(Map(s"/v1/artists/$artistId/albums" -> body)) { (api, requests) =>
        val page = api.getArtistReleaseSummaryPage("user-token", artistId, "album,single", Some("jp"), limit = 1, offset = 0).futureValue

        assert(page.nextOffset.contains(1))
        assert(page.releases.size == 1)
        val release = page.releases.head
        assert(release.spotifyReleaseCode == releaseId)
        assert(release.releaseName == "Release A")
        assert(release.albumType == "single")
        assert(release.albumGroup.isEmpty)
        assert(release.spotifyUrl == s"https://open.spotify.com/album/$releaseId")
        assert(release.images.map(image => (image.url, image.height, image.width)) == Seq(("https://i.scdn.co/image/a", Some(640), Some(640))))
        assert(release.releaseDateText == "2026-07-01")
        assert(release.releaseDatePrecision == "day")
        assert(release.restrictionsJson.contains("""{"reason":"market"}"""))

        val request = requests.asScala.head
        assert(request.path == s"/v1/artists/$artistId/albums")
        assert(queryParameters(request).get("market").contains("JP"))
        assert(queryParameters(request).get("include_groups").contains("album,single"))
        assert(request.authorization == "Bearer user-token")
      }
    }

    Scenario("Get Album と Get Album Tracks の応答を残りのページまで取得してリリース詳細へ変換する") {
      val albumBody =
        s"""{"id":"$releaseId","name":"Release A","album_type":"album","total_tracks":2,
          "uri":"spotify:album:$releaseId","href":"https://api.spotify.com/v1/albums/$releaseId",
          "external_urls":{"spotify":"https://open.spotify.com/album/$releaseId"},
          "images":[{"url":"https://i.scdn.co/image/a","height":640,"width":640}],
          "release_date":"2026","release_date_precision":"year","label":"  Label  A ","genres":[],
          "copyrights":[{"text":"(C) 2026 Label A","type":"C"}],
          "external_ids":{"upc":"123456789012"},
          "artists":[{"id":"$artistId","name":"Artist A"},{"id":"artist-b","name":"Artist B"}],
          "tracks":{"href":"https://api.spotify.com/v1/albums/$releaseId/tracks","limit":1,"offset":0,"total":2,
            "next":"https://api.spotify.com/v1/albums/$releaseId/tracks?offset=1&limit=1","previous":null,
            "items":[{"id":"track-1","name":"Track 1","uri":"spotify:track:track-1","disc_number":1,"track_number":1,
              "duration_ms":1000,"explicit":true,"is_playable":true,"preview_url":null,
              "artists":[{"id":"$artistId","name":"Artist A"}],
              "external_urls":{"spotify":"https://open.spotify.com/track/track-1"}}]}}"""
      val tracksBody =
        s"""{"href":"https://api.spotify.com/v1/albums/$releaseId/tracks","limit":50,"offset":1,"total":2,"next":null,"previous":null,
          "items":[{"id":"track-2","name":"Track 2","uri":"spotify:track:track-2","disc_number":1,"track_number":2,
            "duration_ms":2000,"explicit":false,"is_playable":false,
            "artists":[{"id":"artist-c","name":"Artist C"}]}]}"""
      val summary = model.SpotifyArtistReleaseSummary(
        spotifyReleaseCode = releaseId,
        releaseName = "Summary Name",
        albumType = "single",
        albumGroup = None,
        spotifyReleaseUri = s"spotify:album:$releaseId",
        spotifyUrl = "",
        href = "",
        images = Seq.empty,
        releaseDateText = "2026",
        releaseDatePrecision = "year",
        restrictionsJson = None
      )

      withServer(Map(s"/v1/albums/$releaseId" -> albumBody, s"/v1/albums/$releaseId/tracks" -> tracksBody)) { (api, requests) =>
        val release = api.getArtistRelease("user-token", artistId, summary, Some("JP")).futureValue

        assert(release.spotifyReleaseCode == releaseId)
        assert(release.sourceSpotifyArtistCode == artistId)
        assert(release.albumType == "album")
        assert(release.labelName.contains("Label  A"))
        assert(release.upcCode.contains("123456789012"))
        assert(release.copyrightsJson.contains("""[{"text":"(C) 2026 Label A","type":"c"}]"""))
        assert(release.credits.map(credit => (credit.spotifyArtistCode, credit.artistName)) == Seq((artistId, "Artist A"), ("artist-b", "Artist B")))
        assert(
          release.tracks.map(_.credits.map(credit => (credit.spotifyArtistCode, credit.artistName))) ==
            Seq(Seq((artistId, "Artist A")), Seq(("artist-c", "Artist C")))
        )
        assert(release.availableMarketsJson.isEmpty)
        assert(release.popularity.isEmpty)
        assert(release.totalTracksCount.contains(2))
        assert(
          release.tracks.map(track => (track.spotifyTrackCode, track.trackNumber, track.explicit, track.isPlayable)) ==
            Seq(("track-1", 1, Some(1L), Some(1L)), ("track-2", 2, Some(0L), Some(0L)))
        )

        val captured = requests.asScala.toSeq
        assert(captured.map(_.path) == Seq(s"/v1/albums/$releaseId", s"/v1/albums/$releaseId/tracks"))
        assert(captured.forall(request => queryParameters(request).get("market").contains("JP")))
        assert(queryParameters(captured(1)).get("offset").contains("1"))
        assert(queryParameters(captured(1)).get("limit").contains("50"))
      }
    }
  }

  private case class CapturedRequest(path: String, query: Option[String], authorization: String)

  private def queryParameters(request: CapturedRequest): Map[String, String] =
    request.query.toSeq
      .flatMap(_.split("&"))
      .flatMap(_.split("=", 2).toList match {
        case key :: value :: Nil => Some(java.net.URLDecoder.decode(key, StandardCharsets.UTF_8) -> java.net.URLDecoder.decode(value, StandardCharsets.UTF_8))
        case _ => None
      })
      .toMap

  private def withServer(bodies: Map[String, String])(
      test: (SpotifyArtistReleasesApi, ConcurrentLinkedQueue[CapturedRequest]) => Unit
  ): Unit = {
    val requests = new ConcurrentLinkedQueue[CapturedRequest]()
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext(
      "/v1/",
      exchange => {
        val path = exchange.getRequestURI.getPath
        requests.add(CapturedRequest(path, Option(exchange.getRequestURI.getRawQuery), exchange.getRequestHeaders.getFirst("Authorization")))
        val (status, body) = bodies.get(path).map(200 -> _).getOrElse(404 -> """{"error":{"status":404,"message":"missing"}}""")
        val bytes = body.getBytes(StandardCharsets.UTF_8)
        exchange.sendResponseHeaders(status, bytes.length)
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
      test(new SpotifyArtistReleasesApi(executor, ioDispatcher), requests)
    } finally server.stop(0)
  }

  private object ioDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = ExecutionContext.global.execute(runnable)
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }
}
