package io.github.stoneream.dachshund.infra.db.reader.artist_releases_sync

import com.google.inject.{Inject, Singleton}
import scalikejdbc.*

@Singleton
class ArtistReleasesReader @Inject() () {

  /**
   * 保存済みで、名義も保存済みのリリースの Spotify リリース ID を返す
   */
  def findCreditedSpotifyReleaseCodes(
      spotifyReleaseCodes: Seq[String]
  )(using DBSession): Set[String] = {
    val cleanedCodes = spotifyReleaseCodes.map(_.trim).filter(_.nonEmpty).distinct
    if (cleanedCodes.isEmpty) {
      Set.empty
    } else {
      sql"""
        select
          ar.spotify_release_code
        from
          artist_release ar
        where
          ${sqls.in(sqls"ar.spotify_release_code", cleanedCodes)}
          and exists (
            select
              1
            from
              artist_release_credit arc
            where
              arc.artist_release_id = ar.id
          )
      """
        .map(_.string("spotify_release_code"))
        .list
        .apply()
        .toSet
    }
  }

  def findIdBySpotifyReleaseCode(
      spotifyReleaseCode: String
  )(using DBSession): Option[Long] =
    sql"""
      select
        id
      from
        artist_release
      where
        spotify_release_code = {spotifyReleaseCode}
      limit 1
    """
      .bindByName("spotifyReleaseCode" -> spotifyReleaseCode)
      .map(_.long("id"))
      .single
      .apply()

  def hasCredits(
      artistReleaseId: Long
  )(using DBSession): Boolean =
    sql"""
      select
        1
      from
        artist_release_credit
      where
        artist_release_id = {artistReleaseId}
      limit 1
    """
      .bindByName("artistReleaseId" -> artistReleaseId)
      .map(_.int(1))
      .single
      .apply()
      .nonEmpty

  def findReleaseTrackIds(
      artistReleaseId: Long
  )(using DBSession): Map[String, Long] =
    sql"""
      select
        id,
        spotify_track_code
      from
        release_track
      where
        artist_release_id = {artistReleaseId}
    """
      .bindByName("artistReleaseId" -> artistReleaseId)
      .map(rs => rs.string("spotify_track_code") -> rs.long("id"))
      .list
      .apply()
      .toMap
}
