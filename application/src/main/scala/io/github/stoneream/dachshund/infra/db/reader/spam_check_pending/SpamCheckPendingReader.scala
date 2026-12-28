package io.github.stoneream.dachshund.infra.db.reader.spam_check_pending

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.spam_check_pending.SpamCheckPendingReader.{PendingRelease, PendingTarget}
import io.github.stoneream.dachshund.model.{QueueJobStatus, SpamCheckVerdict}
import scalikejdbc.*

import java.time.LocalDate

/**
 * スパム判定で UNKNOWN と判定し、ユーザーがまだ判断していないリリース(保留中のリリース)を読む
 */
@Singleton
class SpamCheckPendingReader @Inject() () {
  def findPendingReleases(userId: Long, limit: Int)(using DBSession): Seq[PendingRelease] =
    sql"""
      select
        sc.id as spam_check_id,
        sc.short_reason,
        sc.detail_reason,
        ar.id as artist_release_id,
        ar.release_name,
        ar.release_type,
        ar.release_date_at,
        ar.label_name,
        ar.spotify_url,
        ar.primary_image_url,
        coalesce(nullif(ufa.artist_name, ''), ar.source_spotify_artist_code) as source_artist_name
      from
        user_release_spam_check sc
        inner join artist_release ar on ar.id = sc.artist_release_id
        left join user_followed_artist ufa
          on ufa.user_id = sc.user_id
          and ufa.spotify_artist_code = ar.source_spotify_artist_code
        left join user_new_release_event existing
          on existing.user_id = sc.user_id
          and existing.artist_release_id = sc.artist_release_id
      where
        ${pendingCondition(userId)}
        and ar.release_date_at is not null
      order by
        ar.release_date_at desc,
        ar.release_name asc,
        ar.id asc
      limit ${limit}
    """
      .map { rs =>
        PendingRelease(
          spamCheckId = rs.long("spam_check_id"),
          shortReason = rs.string("short_reason"),
          detailReason = rs.stringOpt("detail_reason").getOrElse(""),
          artistReleaseId = rs.long("artist_release_id"),
          releaseName = rs.string("release_name"),
          releaseType = rs.string("release_type"),
          releaseDate = rs.localDateTime("release_date_at").toLocalDate,
          labelName = rs.stringOpt("label_name"),
          spotifyUrl = rs.string("spotify_url"),
          primaryImageUrl = rs.string("primary_image_url"),
          sourceArtistName = rs.string("source_artist_name")
        )
      }
      .list
      .apply()

  def countPendingReleases(userId: Long)(using DBSession): Int =
    sql"""
      select
        count(*) as pending_count
      from
        user_release_spam_check sc
        inner join artist_release ar on ar.id = sc.artist_release_id
        left join user_new_release_event existing
          on existing.user_id = sc.user_id
          and existing.artist_release_id = sc.artist_release_id
      where
        ${pendingCondition(userId)}
        and ar.release_date_at is not null
    """
      .map(_.int("pending_count"))
      .single
      .apply()
      .getOrElse(0)

  /**
   * ユーザーの保留中のリリースを、判断を保存するためにロックして読む
   */
  def lockPendingTarget(userId: Long, spamCheckId: Long)(using DBSession): Option[PendingTarget] =
    sql"""
      select
        sc.id as spam_check_id,
        ar.id as artist_release_id,
        ar.spotify_release_code,
        ar.source_spotify_artist_code
      from
        user_release_spam_check sc
        inner join artist_release ar on ar.id = sc.artist_release_id
        left join user_new_release_event existing
          on existing.user_id = sc.user_id
          and existing.artist_release_id = sc.artist_release_id
      where
        ${pendingCondition(userId)}
        and sc.id = ${spamCheckId}
      for update of sc
    """
      .map { rs =>
        PendingTarget(
          spamCheckId = rs.long("spam_check_id"),
          artistReleaseId = rs.long("artist_release_id"),
          spotifyReleaseCode = rs.string("spotify_release_code"),
          sourceSpotifyArtistCode = rs.string("source_spotify_artist_code")
        )
      }
      .single
      .apply()

  // 判定後に、判定を待ちきれずにイベントを作成したリリースは保留しない
  private def pendingCondition(userId: Long): SQLSyntax =
    sqls"""
      sc.user_id = ${userId}
      and sc.deleted = 0
      and sc.status = ${QueueJobStatus.Succeeded.dbValue}
      and sc.verdict = ${SpamCheckVerdict.Unknown.dbValue}
      and sc.user_decision is null
      and ar.deleted = 0
      and existing.id is null
    """
}

object SpamCheckPendingReader {
  final case class PendingRelease(
      spamCheckId: Long,
      shortReason: String,
      detailReason: String,
      artistReleaseId: Long,
      releaseName: String,
      releaseType: String,
      releaseDate: LocalDate,
      labelName: Option[String],
      spotifyUrl: String,
      primaryImageUrl: String,
      sourceArtistName: String
  )

  final case class PendingTarget(
      spamCheckId: Long,
      artistReleaseId: Long,
      spotifyReleaseCode: String,
      sourceSpotifyArtistCode: String
  )
}
