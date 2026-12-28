package io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.model.QueueJobStatus
import scalikejdbc.*

import java.time.LocalDateTime

object UserReleaseSpamCheckReader {
  final case class NewTarget(
      userId: Long,
      artistReleaseId: Long
  )

  /**
   * @param attemptCount 今回の試行を含めた試行回数
   */
  final case class ClaimedTarget(
      id: Long,
      userId: Long,
      artistReleaseId: Long,
      attemptCount: Int,
      lockToken: String
  )
}

@Singleton
class UserReleaseSpamCheckReader @Inject() () {
  import UserReleaseSpamCheckReader.*

  /**
   * スパム判定を有効にしたユーザーについて、まだキューにない新着リリースを返す
   *
   * 新着リリースイベントと同じく、フォロー中のアーティストのリリースで、リリース日が releasedFrom 以降のものを対象にする。
   * そのうえで、API キーを登録した後に保存したリリースだけに絞る。
   */
  def findNewTargets(
      releasedFrom: LocalDateTime,
      limit: Int
  )(using DBSession): Seq[NewTarget] =
    sql"""
      select
        s.user_id,
        ar.id as artist_release_id
      from
        user_spam_check_setting s
        inner join user u
          on u.id = s.user_id
          and u.deleted = 0
          and u.enabled = 1
        inner join user_followed_artist ufa
          on ufa.user_id = s.user_id
          and ufa.deleted = 0
          and ufa.first_followed_at is not null
        inner join artist_release ar
          on ar.source_spotify_artist_code = ufa.spotify_artist_code
          and ar.deleted = 0
        left join user_release_spam_check c
          on c.user_id = s.user_id
          and c.artist_release_id = ar.id
      where
        s.deleted = 0
        and ar.created_at >= s.created_at
        and ar.release_date_precision = 'day'
        and ar.release_date_at is not null
        and ar.release_date_at >= {releasedFrom}
        and c.id is null
      order by
        ar.id asc,
        s.user_id asc
      limit {limit}
    """
      .bindByName(
        "releasedFrom" -> releasedFrom,
        "limit" -> limit
      )
      .map(rs => NewTarget(rs.long("user_id"), rs.long("artist_release_id")))
      .list
      .apply()

  /**
   * 判定待ちの対象を取り出し、処理中にする
   */
  def claimDueTargets(
      now: BusinessDateTime,
      batchSize: Int,
      lockToken: String,
      lockedUntil: BusinessDateTime
  )(using DBSession): Seq[ClaimedTarget] = {
    val targets =
      sql"""
        select
          id,
          user_id,
          artist_release_id,
          attempt_count
        from
          user_release_spam_check
        where
          deleted = 0
          and status = {scheduledStatus}
          and next_attempt_at <= {now}
        order by
          next_attempt_at asc,
          id asc
        limit {batchSize}
        for update skip locked
      """
        .bindByName(
          "scheduledStatus" -> QueueJobStatus.Scheduled.dbValue,
          "now" -> now.toLocalDateTime,
          "batchSize" -> batchSize
        )
        .map(rs => ClaimedTarget(rs.long("id"), rs.long("user_id"), rs.long("artist_release_id"), rs.int("attempt_count") + 1, lockToken))
        .list
        .apply()

    if (targets.nonEmpty) {
      // sqls.in と名前付きの値は混ぜられないため、値はすべて補間で渡す
      sql"""
        update
          user_release_spam_check
        set
          status = ${QueueJobStatus.Processing.dbValue},
          attempt_count = attempt_count + 1,
          last_attempted_at = ${now.toLocalDateTime},
          lock_token = ${lockToken},
          locked_until = ${lockedUntil.toLocalDateTime},
          updated_at = ${now.toLocalDateTime},
          updated_user = ${AuditUser.System.dbValue},
          lock_version = lock_version + 1
        where
          ${sqls.in(sqls"id", targets.map(_.id))}
      """.update
        .apply()
    }
    targets
  }

  /**
   * ユーザーごとに、since 以降に判定した件数を返す
   */
  def countJudgedSince(
      userIds: Seq[Long],
      since: BusinessDateTime
  )(using DBSession): Map[Long, Int] =
    if (userIds.isEmpty) {
      Map.empty
    } else {
      sql"""
        select
          user_id,
          count(*) as judged_count
        from
          user_release_spam_check
        where
          ${sqls.in(sqls"user_id", userIds.distinct)}
          and status = ${QueueJobStatus.Succeeded.dbValue}
          and judged_at >= ${since.toLocalDateTime}
          and deleted = 0
        group by
          user_id
      """
        .map(rs => rs.long("user_id") -> rs.int("judged_count"))
        .list
        .apply()
        .toMap
    }
}
