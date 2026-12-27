package io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release

import io.circe.Json
import io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model.{SpotifyArtistCredit, SpotifyArtistRelease, SpotifyArtistReleaseSummary, SpotifyImage, SpotifyReleaseTrack}
import se.michaelthelin.spotify.model_objects.miscellaneous.Restrictions
import se.michaelthelin.spotify.model_objects.specification.{Album, AlbumSimplified, ArtistSimplified, Copyright, ExternalId, ExternalUrl, Image, TrackSimplified}

import scala.jdk.CollectionConverters.*

private[spotify_artist_release] object SpotifyArtistReleaseMapper {
  def toSummary(summary: AlbumSimplified): Option[SpotifyArtistReleaseSummary] =
    Option(summary.getId).map(_.trim).filter(_.nonEmpty).map { releaseCode =>
      SpotifyArtistReleaseSummary(
        spotifyReleaseCode = releaseCode,
        releaseName = Option(summary.getName).getOrElse(""),
        albumType = Option(summary.getAlbumType).map(_.getType).getOrElse(""),
        // album_group は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため None とする
        albumGroup = Option.empty[String],
        spotifyReleaseUri = Option(summary.getUri).getOrElse(""),
        spotifyUrl = Option(summary.getExternalUrls).flatMap(spotifyUrl).getOrElse(""),
        href = Option(summary.getHref).getOrElse(""),
        images = Option(summary.getImages).map(_.toSeq.map(toSpotifyImage)).getOrElse(Seq.empty),
        releaseDateText = Option(summary.getReleaseDate).getOrElse(""),
        releaseDatePrecision = Option(summary.getReleaseDatePrecision).map(_.getPrecision).getOrElse(""),
        restrictionsJson = Option(summary.getRestrictions).map(restrictionsJson)
      )
    }

  def toRelease(
      sourceSpotifyArtistCode: String,
      summary: SpotifyArtistReleaseSummary,
      detail: Album,
      tracks: Seq[TrackSimplified]
  ): SpotifyArtistRelease = {
    val images = Option(detail.getImages).map(_.toSeq.map(toSpotifyImage)).getOrElse(summary.images)
    val primaryImage = images.headOption
    val externalIds = externalIdMap(Option(detail.getExternalIds))
    val releaseDateText = Option(detail.getReleaseDate).getOrElse(summary.releaseDateText)
    val releaseDatePrecision = Option(detail.getReleaseDatePrecision)
      .map(_.getPrecision)
      .getOrElse(summary.releaseDatePrecision)
    val totalTracksCount = Some(tracks.size)
    val albumType = Option(detail.getAlbumType).map(_.getType).getOrElse(summary.albumType)
    val labelName = Option(detail.getLabel).map(_.trim).filter(_.nonEmpty)

    SpotifyArtistRelease(
      spotifyReleaseCode = Option(detail.getId).map(_.trim).filter(_.nonEmpty).getOrElse(summary.spotifyReleaseCode),
      sourceSpotifyArtistCode = sourceSpotifyArtistCode,
      releaseName = Option(detail.getName).getOrElse(summary.releaseName),
      releaseType = SpotifyReleaseType.fromAlbumType(albumType),
      albumType = albumType,
      albumGroup = summary.albumGroup,
      spotifyReleaseUri = Option(detail.getUri).getOrElse(summary.spotifyReleaseUri),
      spotifyUrl = Option(detail.getExternalUrls).flatMap(spotifyUrl).getOrElse(summary.spotifyUrl),
      href = Option(detail.getHref).getOrElse(summary.href),
      primaryImageUrl = primaryImage.map(_.url).getOrElse(""),
      primaryImageHeight = primaryImage.flatMap(_.height),
      primaryImageWidth = primaryImage.flatMap(_.width),
      imagesJson = nonEmptyJsonArray(images.map(imageJson)),
      releaseDateText = releaseDateText,
      releaseDatePrecision = releaseDatePrecision,
      releaseDateAt = SpotifyReleaseDate.releaseDateAt(releaseDateText, releaseDatePrecision),
      totalTracksCount = totalTracksCount,
      labelName = labelName,
      normalizedLabelName = labelName.map(normalizeLabelName),
      externalIdsJson = nonEmptyJsonObject(externalIds),
      upcCode = externalIds.get("upc"),
      eanCode = externalIds.get("ean"),
      isrcCode = externalIds.get("isrc"),
      copyrightsJson = nonEmptyJsonArray(Option(detail.getCopyrights).map(_.toSeq).getOrElse(Seq.empty).map(copyrightJson)),
      // available_markets と popularity は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため None とする
      availableMarketsJson = Option.empty[String],
      genresJson = nonEmptyJsonArray(Option(detail.getGenres).map(_.toSeq).getOrElse(Seq.empty).map(Json.fromString)),
      restrictionsJson = summary.restrictionsJson,
      popularity = Option.empty[Int],
      credits = toCredits(detail.getArtists),
      tracks = tracks.flatMap(toReleaseTrack)
    )
  }

  private def toReleaseTrack(track: TrackSimplified): Option[SpotifyReleaseTrack] =
    Option(track.getId).map(_.trim).filter(_.nonEmpty).map { trackCode =>
      SpotifyReleaseTrack(
        spotifyTrackCode = trackCode,
        trackName = Option(track.getName).getOrElse(""),
        spotifyTrackUri = Option(track.getUri).getOrElse(""),
        spotifyUrl = Option(track.getExternalUrls).flatMap(spotifyUrl).getOrElse(""),
        href = Option(track.getHref).getOrElse(""),
        discNumber = Option(track.getDiscNumber).map(_.toInt).getOrElse(0),
        trackNumber = Option(track.getTrackNumber).map(_.toInt).getOrElse(0),
        durationMs = Option(track.getDurationMs).map(_.toInt),
        explicit = Option(track.getExplicit).map(value => booleanLong(value.booleanValue())),
        isPlayable = Option(track.getIsPlayable).map(value => booleanLong(value.booleanValue())),
        isLocal = Option.empty[Long],
        // linked_from と available_markets は Spotify Web API の仕様で非推奨となり spotify-web-api-java 10.0.0 で取得できなくなったため None とする
        linkedFromSpotifyTrackCode = Option.empty[String],
        linkedFromSpotifyTrackUri = Option.empty[String],
        previewUrl = Option(track.getPreviewUrl),
        externalIdsJson = Option.empty[String],
        isrcCode = Option.empty[String],
        eanCode = Option.empty[String],
        upcCode = Option.empty[String],
        availableMarketsJson = Option.empty[String],
        restrictionsJson = Option.empty[String],
        popularity = Option.empty[Int],
        credits = toCredits(track.getArtists)
      )
    }

  private def toCredits(artists: Array[ArtistSimplified]): Seq[SpotifyArtistCredit] =
    Option(artists).map(_.toSeq).getOrElse(Seq.empty).flatMap { artist =>
      Option(artist).flatMap(value => Option(value.getId)).map(_.trim).filter(_.nonEmpty).map { artistCode =>
        SpotifyArtistCredit(
          spotifyArtistCode = artistCode,
          artistName = Option(artist.getName).getOrElse("")
        )
      }
    }

  private def spotifyUrl(externalUrl: ExternalUrl): Option[String] =
    Option(externalUrl.get("spotify")).map(_.trim).filter(_.nonEmpty)

  private def externalIdMap(externalId: Option[ExternalId]): Map[String, String] =
    externalId
      .flatMap(value => Option(value.getExternalIds))
      .map(_.asScala.toMap.view.mapValues(Option(_).getOrElse("")).toMap)
      .getOrElse(Map.empty)

  private def normalizeLabelName(labelName: String): String =
    labelName.trim.toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ")

  private def booleanLong(value: Boolean): Long =
    if (value) 1L else 0L

  private def toSpotifyImage(image: Image): SpotifyImage =
    SpotifyImage(
      url = Option(image.getUrl).getOrElse(""),
      height = Option(image.getHeight).map(_.toInt),
      width = Option(image.getWidth).map(_.toInt)
    )

  private def imageJson(image: SpotifyImage): Json =
    Json.obj(
      "url" -> Option(image.url).map(Json.fromString).getOrElse(Json.Null),
      "height" -> image.height.map(Json.fromInt).getOrElse(Json.Null),
      "width" -> image.width.map(Json.fromInt).getOrElse(Json.Null)
    )

  private def copyrightJson(copyright: Copyright): Json =
    Json.obj(
      "text" -> Option(copyright.getText).map(Json.fromString).getOrElse(Json.Null),
      "type" -> Option(copyright.getType).map(value => Json.fromString(value.getType)).getOrElse(Json.Null)
    )

  private def restrictionsJson(restrictions: Restrictions): String =
    Json
      .obj(
        "reason" -> Option(restrictions.getReason).map(Json.fromString).getOrElse(Json.Null)
      )
      .noSpaces

  private def nonEmptyJsonArray(values: Seq[Json]): Option[String] =
    Option.when(values.nonEmpty)(Json.arr(values*).noSpaces)

  private def nonEmptyJsonObject(values: Map[String, String]): Option[String] =
    Option.when(values.nonEmpty) {
      Json
        .obj(values.toSeq.sortBy(_._1).map { case (key, value) =>
          key -> Json.fromString(value)
        }*)
        .noSpaces
    }
}
