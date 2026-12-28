package io.github.stoneream.dachshund.infra.db.reader.spam_check_review

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.spam_check_review.SpamCheckReviewReader.{ReviewList, ReviewRelease, ReviewTarget}
import io.github.stoneream.dachshund.model.{QueueJobStatus, SpamCheckUserDecision, SpamCheckVerdict}
import scalikejdbc.*

import java.time.LocalDate

/**
 * スパム判定の結果をユーザーが確かめる画面(保留中画面、除外履歴画面)に表示するリリースを読む
 */
@Singleton
class SpamCheckReviewReader @Inject() () {
  def findReleases(list: ReviewList, userId: Long, limit: Int)(using DBSession): Seq[ReviewRelease] =
    sql"""
      select
        sc.id as spam_check_id,
        sc.short_reason,
        sc.detail_reason,
        sc.user_decision,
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
        ${condition(list, userId)}
        and ar.release_date_at is not null
      order by
        ar.release_date_at desc,
        ar.release_name asc,
        ar.id asc
      limit ${limit}
    """
      .map { rs =>
        ReviewRelease(
          spamCheckId = rs.long("spam_check_id"),
          shortReason = rs.string("short_reason"),
          detailReason = rs.stringOpt("detail_reason").getOrElse(""),
          excludedByUser = rs.stringOpt("user_decision").contains(SpamCheckUserDecision.Exclude.dbValue),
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

  def countReleases(list: ReviewList, userId: Long)(using DBSession): Int =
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
        ${condition(list, userId)}
        and ar.release_date_at is not null
    """
      .map(_.int("pending_count"))
      .single
      .apply()
      .getOrElse(0)

  /**
   * 一覧に表示するリリースを、ユーザーの判断を保存するためにロックして読む
   */
  def lockTarget(list: ReviewList, userId: Long, spamCheckId: Long)(using DBSession): Option[ReviewTarget] =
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
        ${condition(list, userId)}
        and sc.id = ${spamCheckId}
      for update of sc
    """
      .map { rs =>
        ReviewTarget(
          spamCheckId = rs.long("spam_check_id"),
          artistReleaseId = rs.long("artist_release_id"),
          spotifyReleaseCode = rs.string("spotify_release_code"),
          sourceSpotifyArtistCode = rs.string("source_spotify_artist_code")
        )
      }
      .single
      .apply()

  // 判定を待ちきれずに、判定より前にイベントを作成したリリースは表示しない
  private def condition(list: ReviewList, userId: Long): SQLSyntax = {
    val listCondition = list match {
      case ReviewList.Pending =>
        sqls"sc.verdict = ${SpamCheckVerdict.Unknown.dbValue} and sc.user_decision is null"
      case ReviewList.Excluded =>
        sqls"""(
          (sc.verdict = ${SpamCheckVerdict.Spam.dbValue} and sc.user_decision is null)
          or sc.user_decision = ${SpamCheckUserDecision.Exclude.dbValue}
        )"""
    }
    sqls"""
      sc.user_id = ${userId}
      and sc.deleted = 0
      and sc.status = ${QueueJobStatus.Succeeded.dbValue}
      and ${listCondition}
      and ar.deleted = 0
      and existing.id is null
    """
  }
}

object SpamCheckReviewReader {
  enum ReviewList {

    /** UNKNOWN と判定し、ユーザーがまだ判断していないリリース */
    case Pending

    /** SPAM と判定したリリースと、保留中画面でユーザーが除外したリリース */
    case Excluded
  }

  /**
   * @param excludedByUser 保留中画面でユーザーが除外したか
   */
  final case class ReviewRelease(
      spamCheckId: Long,
      shortReason: String,
      detailReason: String,
      excludedByUser: Boolean,
      artistReleaseId: Long,
      releaseName: String,
      releaseType: String,
      releaseDate: LocalDate,
      labelName: Option[String],
      spotifyUrl: String,
      primaryImageUrl: String,
      sourceArtistName: String
  )

  final case class ReviewTarget(
      spamCheckId: Long,
      artistReleaseId: Long,
      spotifyReleaseCode: String,
      sourceSpotifyArtistCode: String
  )
}
