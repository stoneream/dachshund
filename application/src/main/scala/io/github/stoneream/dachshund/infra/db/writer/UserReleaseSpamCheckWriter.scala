package io.github.stoneream.dachshund.infra.db.writer

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.model.{QueueJobStatus, SpamCheckUserDecision}
import scalikejdbc.*

object UserReleaseSpamCheckWriter {
  final case class Judgement(
      verdict: String,
      shortReason: String,
      detailReason: String,
      modelCode: String,
      inputTokens: Int,
      outputTokens: Int
  )
}

@Singleton
class UserReleaseSpamCheckWriter @Inject() () {
  import UserReleaseSpamCheckWriter.Judgement

  /**
   * 判定対象をキューに積む。既にある組み合わせは無視する
   */
  def insertTargets(
      targets: Seq[(Long, Long)],
      now: BusinessDateTime
  )(using DBSession): Int =
    targets.map { case (userId, artistReleaseId) =>
      sql"""
        insert ignore into user_release_spam_check (
          user_id,
          artist_release_id,
          status,
          next_attempt_at,
          created_at,
          updated_at,
          created_user,
          updated_user
        ) values (
          {userId},
          {artistReleaseId},
          {status},
          {now},
          {now},
          {now},
          {systemUser},
          {systemUser}
        )
      """
        .bindByName(
          "userId" -> userId,
          "artistReleaseId" -> artistReleaseId,
          "status" -> QueueJobStatus.Scheduled.dbValue,
          "now" -> now.toLocalDateTime,
          "systemUser" -> AuditUser.System.dbValue
        )
        .update
        .apply()
    }.sum

  /**
   * 処理中のままロック期限を過ぎた対象を、判定待ちに戻す
   */
  def recoverStaleProcessing(now: BusinessDateTime)(using DBSession): Int =
    sql"""
      update
        user_release_spam_check
      set
        status = {scheduledStatus},
        lock_token = '',
        locked_until = null,
        updated_at = {now},
        updated_user = {systemUser},
        lock_version = lock_version + 1
      where
        status = {processingStatus}
        and locked_until is not null
        and locked_until <= {now}
        and deleted = 0
    """
      .bindByName(
        "scheduledStatus" -> QueueJobStatus.Scheduled.dbValue,
        "processingStatus" -> QueueJobStatus.Processing.dbValue,
        "now" -> now.toLocalDateTime,
        "systemUser" -> AuditUser.System.dbValue
      )
      .update
      .apply()

  def markSucceeded(
      id: Long,
      lockToken: String,
      judgement: Judgement,
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      update
        user_release_spam_check
      set
        status = {succeededStatus},
        verdict = {verdict},
        short_reason = {shortReason},
        detail_reason = {detailReason},
        model_code = {modelCode},
        input_tokens = {inputTokens},
        output_tokens = {outputTokens},
        judged_at = {now},
        next_attempt_at = null,
        last_error_type = '',
        lock_token = '',
        locked_until = null,
        completed_at = {now},
        updated_at = {now},
        updated_user = {systemUser},
        lock_version = lock_version + 1
      where
        id = {id}
        and lock_token = {lockToken}
        and status = {processingStatus}
    """
      .bindByName(
        "succeededStatus" -> QueueJobStatus.Succeeded.dbValue,
        "processingStatus" -> QueueJobStatus.Processing.dbValue,
        "verdict" -> judgement.verdict,
        "shortReason" -> judgement.shortReason,
        "detailReason" -> judgement.detailReason,
        "modelCode" -> judgement.modelCode,
        "inputTokens" -> judgement.inputTokens,
        "outputTokens" -> judgement.outputTokens,
        "now" -> now.toLocalDateTime,
        "systemUser" -> AuditUser.System.dbValue,
        "id" -> id,
        "lockToken" -> lockToken
      )
      .update
      .apply()

  /**
   * 失敗した対象を、nextAttemptAt 以降に再試行する判定待ちに戻す
   */
  def markRetry(
      id: Long,
      lockToken: String,
      errorType: String,
      nextAttemptAt: BusinessDateTime,
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      update
        user_release_spam_check
      set
        status = {scheduledStatus},
        next_attempt_at = {nextAttemptAt},
        last_failed_at = {now},
        last_error_type = {errorType},
        lock_token = '',
        locked_until = null,
        updated_at = {now},
        updated_user = {systemUser},
        lock_version = lock_version + 1
      where
        id = {id}
        and lock_token = {lockToken}
        and status = {processingStatus}
    """
      .bindByName(
        "scheduledStatus" -> QueueJobStatus.Scheduled.dbValue,
        "processingStatus" -> QueueJobStatus.Processing.dbValue,
        "nextAttemptAt" -> nextAttemptAt.toLocalDateTime,
        "errorType" -> errorType,
        "now" -> now.toLocalDateTime,
        "systemUser" -> AuditUser.System.dbValue,
        "id" -> id,
        "lockToken" -> lockToken
      )
      .update
      .apply()

  /**
   * 判定しないことが確定した対象を、status(BLOCKED または SKIPPED)で終える
   */
  def markFinishedWithoutJudgement(
      id: Long,
      lockToken: String,
      status: QueueJobStatus,
      errorType: String,
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      update
        user_release_spam_check
      set
        status = {status},
        next_attempt_at = null,
        last_failed_at = {now},
        last_error_type = {errorType},
        lock_token = '',
        locked_until = null,
        completed_at = {now},
        updated_at = {now},
        updated_user = {systemUser},
        lock_version = lock_version + 1
      where
        id = {id}
        and lock_token = {lockToken}
        and status = {processingStatus}
    """
      .bindByName(
        "status" -> status.dbValue,
        "processingStatus" -> QueueJobStatus.Processing.dbValue,
        "errorType" -> errorType,
        "now" -> now.toLocalDateTime,
        "systemUser" -> AuditUser.System.dbValue,
        "id" -> id,
        "lockToken" -> lockToken
      )
      .update
      .apply()

  /**
   * 保留中のリリースについて、ユーザーが選んだ扱いを保存する
   */
  def markUserDecision(
      id: Long,
      userId: Long,
      decision: SpamCheckUserDecision,
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      update
        user_release_spam_check
      set
        user_decision = {decision},
        user_decided_at = {now},
        updated_at = {now},
        updated_user = {updatedUser},
        lock_version = lock_version + 1
      where
        id = {id}
        and user_id = {userId}
        and user_decision is null
    """
      .bindByName(
        "decision" -> decision.dbValue,
        "now" -> now.toLocalDateTime,
        "updatedUser" -> AuditUser.User(userId).dbValue,
        "id" -> id,
        "userId" -> userId
      )
      .update
      .apply()

  /**
   * 除外履歴画面で除外を取り消したリリースについて、ユーザーが追加を選んだことを保存する。
   * SPAM と判定したリリースと、保留中画面で除外したリリースのどちらにも使う
   */
  def markRestored(
      id: Long,
      userId: Long,
      now: BusinessDateTime
  )(using DBSession): Int =
    sql"""
      update
        user_release_spam_check
      set
        user_decision = {decision},
        user_decided_at = {now},
        updated_at = {now},
        updated_user = {updatedUser},
        lock_version = lock_version + 1
      where
        id = {id}
        and user_id = {userId}
        and (user_decision is null or user_decision = {excludeDecision})
    """
      .bindByName(
        "decision" -> SpamCheckUserDecision.AddToPlaylist.dbValue,
        "excludeDecision" -> SpamCheckUserDecision.Exclude.dbValue,
        "now" -> now.toLocalDateTime,
        "updatedUser" -> AuditUser.User(userId).dbValue,
        "id" -> id,
        "userId" -> userId
      )
      .update
      .apply()
}
