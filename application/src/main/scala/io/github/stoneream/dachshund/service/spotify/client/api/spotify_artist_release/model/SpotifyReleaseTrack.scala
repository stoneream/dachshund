package io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model

final case class SpotifyReleaseTrack(
    spotifyTrackCode: String,
    trackName: String,
    spotifyTrackUri: String,
    spotifyUrl: String,
    href: String,
    discNumber: Int,
    trackNumber: Int,
    durationMs: Option[Int],
    explicit: Option[Long],
    isPlayable: Option[Long],
    isLocal: Option[Long],
    // linked_from は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため常に None。DB カラムを残すため項目は維持する
    linkedFromSpotifyTrackCode: Option[String],
    linkedFromSpotifyTrackUri: Option[String],
    previewUrl: Option[String],
    externalIdsJson: Option[String],
    isrcCode: Option[String],
    eanCode: Option[String],
    upcCode: Option[String],
    // available_markets は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため常に None。DB カラムを残すため項目は維持する
    availableMarketsJson: Option[String],
    restrictionsJson: Option[String],
    popularity: Option[Int],
    credits: Seq[SpotifyArtistCredit]
)
