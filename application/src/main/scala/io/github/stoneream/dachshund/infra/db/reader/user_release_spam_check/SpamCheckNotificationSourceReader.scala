package io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check

import com.google.inject.{Inject, Singleton}
import scalikejdbc.*

object SpamCheckNotificationSourceReader {

  /**
   * @param hasEvent 判定を待ちきれずに、新着リリースイベントを作成済みか
   */
  final case class ProcessedTarget(
      id: Long,
      status: String,
      verdict: Option[String],
      shortReason: String,
      lastErrorType: String,
      releaseName: String,
      spotifyUrl: String,
      sourceArtistName: String,
      hasEvent: Boolean
  )
}

/**
 * スパム判定を終えた対象について、webhook の通知に載せる情報を読む
 */
@Singleton
class SpamCheckNotificationSourceReader @Inject() () {
  import SpamCheckNotificationSourceReader.*

  def find(userId: Long, ids: Seq[Long])(using DBSession): Seq[ProcessedTarget] =
    if (ids.isEmpty) Seq.empty
    else
      sql"""
        select
          sc.id,
          sc.status,
          sc.verdict,
          sc.short_reason,
          sc.last_error_type,
          ar.release_name,
          ar.spotify_url,
          coalesce(nullif(ufa.artist_name, ''), ar.source_spotify_artist_code) as source_artist_name,
          existing.id is not null as has_event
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
          sc.user_id = ${userId}
          and ${sqls.in(sqls"sc.id", ids)}
          and sc.deleted = 0
        order by
          sc.id asc
      """
        .map(rs =>
          ProcessedTarget(
            id = rs.long("id"),
            status = rs.string("status"),
            verdict = rs.stringOpt("verdict"),
            shortReason = rs.string("short_reason"),
            lastErrorType = rs.string("last_error_type"),
            releaseName = rs.string("release_name"),
            spotifyUrl = rs.string("spotify_url"),
            sourceArtistName = rs.string("source_artist_name"),
            hasEvent = rs.boolean("has_event")
          )
        )
        .list
        .apply()
}
