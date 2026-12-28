package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.step

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check.UserReleaseSpamCheckReader
import io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check.UserReleaseSpamCheckReader.ClaimedTarget
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserReleaseSpamCheckWriter
import io.github.stoneream.dachshund.infra.db.writer.UserReleaseSpamCheckWriter.Judgement
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.model.QueueJobStatus

import scala.concurrent.Future
import scala.concurrent.duration.DurationInt

private[user_release_spam_check] object SpamCheckQueueStep {
  final case class Prepared(
      enqueuedCount: Int,
      claimed: Seq[ClaimedTarget]
  )
}

/**
 * 判定対象のキューを読み書きする
 */
@Singleton
private[user_release_spam_check] class SpamCheckQueueStep @Inject() (
    databaseTransaction: DatabaseTransaction,
    reader: UserReleaseSpamCheckReader,
    writer: UserReleaseSpamCheckWriter,
    databaseExecutor: DatabaseExecutor
) {
  import SpamCheckQueueStep.Prepared

  // 新着リリースイベントの作成対象と同じく、リリース日が 30 日前以降のものを判定する
  private val ReleaseLookback = 30.days

  /**
   * ロック期限切れの対象を戻し、新しい判定対象を積んでから、判定する対象を取り出す
   */
  def prepare(
      now: BusinessDateTime,
      batchSize: Int,
      lockToken: String,
      lockedUntil: BusinessDateTime
  ): Future[Prepared] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        writer.recoverStaleProcessing(now)
        val releasedFrom = now.minus(ReleaseLookback).toLocalDate.atStartOfDay()
        val newTargets = reader.findNewTargets(releasedFrom, limit = batchSize * 10)
        val enqueuedCount = writer.insertTargets(newTargets.map(target => target.userId -> target.artistReleaseId), now)
        val claimed = reader.claimDueTargets(now, batchSize, lockToken, lockedUntil)
        Prepared(enqueuedCount = enqueuedCount, claimed = claimed)
      }
    }(using databaseExecutor)

  /**
   * ユーザーごとに、業務日の 0:00 以降に判定した件数を返す
   */
  def countJudgedToday(userIds: Seq[Long], now: BusinessDateTime): Future[Map[Long, Int]] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        val startOfBusinessDate = BusinessDateTime.from(now.asOffsetDateTime.toLocalDate.atStartOfDay().atOffset(now.asOffsetDateTime.getOffset))
        reader.countJudgedSince(userIds, startOfBusinessDate)
      }
    }(using databaseExecutor)

  def markSucceeded(target: ClaimedTarget, judgement: Judgement, now: BusinessDateTime): Future[Unit] =
    write(writer.markSucceeded(target.id, target.lockToken, judgement, now)(using _))

  def markRetry(target: ClaimedTarget, errorType: String, nextAttemptAt: BusinessDateTime, now: BusinessDateTime): Future[Unit] =
    write(writer.markRetry(target.id, target.lockToken, errorType, nextAttemptAt, now)(using _))

  def markFinishedWithoutJudgement(target: ClaimedTarget, status: QueueJobStatus, errorType: String, now: BusinessDateTime): Future[Unit] =
    write(writer.markFinishedWithoutJudgement(target.id, target.lockToken, status, errorType, now)(using _))

  private def write(update: scalikejdbc.DBSession => Int): Future[Unit] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master)(update)
      ()
    }(using databaseExecutor)
}
