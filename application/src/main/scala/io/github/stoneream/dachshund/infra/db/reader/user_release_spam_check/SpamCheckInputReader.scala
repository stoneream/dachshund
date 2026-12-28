package io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.service.claude.model.SpamCheckInput
import scalikejdbc.*

/**
 * スパム判定でモデルに渡すリリースの情報を読み込む
 */
@Singleton
class SpamCheckInputReader @Inject() () {
  private val PastReleaseLimit = 10

  def find(
      userId: Long,
      artistReleaseId: Long
  )(using DBSession): Option[SpamCheckInput] =
    findRelease(userId, artistReleaseId).map { row =>
      val pastRows = findPastReleases(row.sourceSpotifyArtistCode, artistReleaseId)
      val credits = findReleaseCredits(artistReleaseId +: pastRows.map(_.id))
      SpamCheckInput(
        followedArtistName = row.followedArtistName,
        release = row.toRelease(credits.getOrElse(artistReleaseId, Seq.empty)),
        tracks = findTracks(artistReleaseId),
        pastReleases = pastRows.map(past => past.toRelease(credits.getOrElse(past.id, Seq.empty)))
      )
    }

  private final case class ReleaseRow(
      id: Long,
      sourceSpotifyArtistCode: String,
      followedArtistName: String,
      name: String,
      releaseType: String,
      releaseDate: String,
      labelName: Option[String],
      copyrightsJson: Option[String]
  ) {
    def toRelease(credits: Seq[String]): SpamCheckInput.Release =
      SpamCheckInput.Release(
        name = name,
        releaseType = releaseType,
        releaseDate = releaseDate,
        labelName = labelName,
        copyrightsJson = copyrightsJson,
        credits = credits
      )
  }

  private def findRelease(userId: Long, artistReleaseId: Long)(using DBSession): Option[ReleaseRow] =
    sql"""
      select
        ar.id,
        ar.source_spotify_artist_code,
        coalesce(ufa.artist_name, '') as followed_artist_name,
        ar.release_name,
        ar.release_type,
        ar.release_date_text,
        ar.label_name,
        ar.copyrights_json
      from
        artist_release ar
        left join user_followed_artist ufa
          on ufa.user_id = {userId}
          and ufa.spotify_artist_code = ar.source_spotify_artist_code
          and ufa.deleted = 0
      where
        ar.id = {artistReleaseId}
        and ar.deleted = 0
      limit 1
    """
      .bindByName("userId" -> userId, "artistReleaseId" -> artistReleaseId)
      .map(releaseRow)
      .single
      .apply()

  private def findPastReleases(sourceSpotifyArtistCode: String, artistReleaseId: Long)(using DBSession): Seq[ReleaseRow] =
    sql"""
      select
        ar.id,
        ar.source_spotify_artist_code,
        '' as followed_artist_name,
        ar.release_name,
        ar.release_type,
        ar.release_date_text,
        ar.label_name,
        ar.copyrights_json
      from
        artist_release ar
      where
        ar.source_spotify_artist_code = {sourceSpotifyArtistCode}
        and ar.id <> {artistReleaseId}
        and ar.deleted = 0
      order by
        ar.release_date_at desc,
        ar.id desc
      limit {limit}
    """
      .bindByName(
        "sourceSpotifyArtistCode" -> sourceSpotifyArtistCode,
        "artistReleaseId" -> artistReleaseId,
        "limit" -> PastReleaseLimit
      )
      .map(releaseRow)
      .list
      .apply()

  private def findReleaseCredits(artistReleaseIds: Seq[Long])(using DBSession): Map[Long, Seq[String]] =
    sql"""
      select
        artist_release_id,
        artist_name
      from
        artist_release_credit
      where
        ${sqls.in(sqls"artist_release_id", artistReleaseIds)}
        and deleted = 0
      order by
        artist_release_id asc,
        credit_order asc
    """
      .map(rs => rs.long("artist_release_id") -> rs.string("artist_name"))
      .list
      .apply()
      .groupMap(_._1)(_._2)

  private def findTracks(artistReleaseId: Long)(using DBSession): Seq[SpamCheckInput.Track] = {
    val tracks =
      sql"""
        select
          id,
          disc_number,
          track_number,
          track_name
        from
          release_track
        where
          artist_release_id = {artistReleaseId}
          and deleted = 0
        order by
          disc_number asc,
          track_number asc,
          id asc
      """
        .bindByName("artistReleaseId" -> artistReleaseId)
        .map(rs => (rs.long("id"), rs.int("disc_number"), rs.int("track_number"), rs.string("track_name")))
        .list
        .apply()

    val credits =
      if (tracks.isEmpty) Map.empty[Long, Seq[String]]
      else
        sql"""
          select
            release_track_id,
            artist_name
          from
            release_track_credit
          where
            ${sqls.in(sqls"release_track_id", tracks.map(_._1))}
            and deleted = 0
          order by
            release_track_id asc,
            credit_order asc
        """
          .map(rs => rs.long("release_track_id") -> rs.string("artist_name"))
          .list
          .apply()
          .groupMap(_._1)(_._2)

    tracks.map { case (id, discNumber, trackNumber, name) =>
      SpamCheckInput.Track(discNumber, trackNumber, name, credits.getOrElse(id, Seq.empty))
    }
  }

  private def releaseRow(rs: WrappedResultSet): ReleaseRow =
    ReleaseRow(
      id = rs.long("id"),
      sourceSpotifyArtistCode = rs.string("source_spotify_artist_code"),
      followedArtistName = rs.string("followed_artist_name"),
      name = rs.string("release_name"),
      releaseType = rs.string("release_type"),
      releaseDate = rs.string("release_date_text"),
      labelName = rs.stringOpt("label_name"),
      copyrightsJson = rs.stringOpt("copyrights_json")
    )
}
