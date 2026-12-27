package io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model

import java.time.LocalDateTime

final case class SpotifyArtistRelease(
    spotifyReleaseCode: String,
    sourceSpotifyArtistCode: String,
    releaseName: String,
    releaseType: String,
    albumType: String,
    // album_group は SpotifyArtistReleaseSummary から引き継ぐため常に None
    albumGroup: Option[String],
    spotifyReleaseUri: String,
    spotifyUrl: String,
    href: String,
    primaryImageUrl: String,
    primaryImageHeight: Option[Int],
    primaryImageWidth: Option[Int],
    imagesJson: Option[String],
    releaseDateText: String,
    releaseDatePrecision: String,
    releaseDateAt: Option[LocalDateTime],
    totalTracksCount: Option[Int],
    labelName: Option[String],
    normalizedLabelName: Option[String],
    externalIdsJson: Option[String],
    upcCode: Option[String],
    eanCode: Option[String],
    isrcCode: Option[String],
    copyrightsJson: Option[String],
    // available_markets は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため常に None。DB カラムを残すため項目は維持する
    availableMarketsJson: Option[String],
    genresJson: Option[String],
    restrictionsJson: Option[String],
    // popularity は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため常に None。DB カラムを残すため項目は維持する
    popularity: Option[Int],
    credits: Seq[SpotifyArtistCredit],
    tracks: Seq[SpotifyReleaseTrack]
)
