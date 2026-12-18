package io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model

final case class SpotifyArtistReleaseSummary(
    spotifyReleaseCode: String,
    releaseName: String,
    albumType: String,
    // album_group は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため常に None。DB カラムを残すため項目は維持する
    albumGroup: Option[String],
    spotifyReleaseUri: String,
    spotifyUrl: String,
    href: String,
    images: Seq[SpotifyImage],
    releaseDateText: String,
    releaseDatePrecision: String,
    restrictionsJson: Option[String]
)
