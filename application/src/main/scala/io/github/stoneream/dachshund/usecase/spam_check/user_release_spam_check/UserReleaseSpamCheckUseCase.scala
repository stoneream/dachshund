package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check.UserReleaseSpamCheckReader.ClaimedTarget
import io.github.stoneream.dachshund.infra.db.writer.UserReleaseSpamCheckWriter.Judgement
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.executor.Executors.DefaultExecutor
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.QueueJobStatus
import io.github.stoneream.dachshund.service.claude.{ClaudeApiClient, ClaudeApiClientException}
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.step.LoadSpamCheckContextStep.{Credential, CredentialResult}
import io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.step.{LoadSpamCheckContextStep, SpamCheckNotificationStep, SpamCheckQueueStep}
import io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.{UserReleaseSpamCheckUseCaseException as UseCaseException, UserReleaseSpamCheckUseCaseInput as UseCaseInput, UserReleaseSpamCheckUseCaseOutput as UseCaseOutput}

import java.util.UUID
import scala.concurrent.Future
import scala.concurrent.duration.*
import scala.util.control.NonFatal

/**
 * スパム判定を有効にしたユーザーの新着リリースを、Claude API で判定して結果を保存する
 *
 * 新着リリースイベントの作成は、保存した判定結果を見て user-new-release-events-sync が行う。
 * ユーザーに知らせる結果は、webhook の通知キューに積む。
 */
@Singleton
class UserReleaseSpamCheckUseCase @Inject() (
    queueStep: SpamCheckQueueStep,
    loadContextStep: LoadSpamCheckContextStep,
    notificationStep: SpamCheckNotificationStep,
    claudeApiClient: ClaudeApiClient,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {
  import UserReleaseSpamCheckUseCase.*

  private given DefaultExecutor = defaultExecutor

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] = {
    val lockToken = UUID.randomUUID().toString
    (for {
      prepared <- queueStep.prepare(input.now, input.batchSize, lockToken, input.now.plus(input.processingLease))
      outcomes <- sequentially(prepared.claimed.groupBy(_.userId).toSeq.sortBy(_._1)) { case (userId, targets) =>
        processUser(userId, targets.sortBy(_.id), input.now)
      }
    } yield {
      val flattened = outcomes.flatten
      val output = UseCaseOutput(
        enqueuedCount = prepared.enqueuedCount,
        judgedCount = flattened.count(_ == Outcome.Judged),
        retryCount = flattened.count(_ == Outcome.Retried),
        skippedCount = flattened.count(_ == Outcome.Skipped),
        blockedCount = flattened.count(_ == Outcome.Blocked)
      )
      info(
        "スパム判定を実行しました",
        kv("spamCheck.enqueuedCount", output.enqueuedCount),
        kv("spamCheck.claimedCount", prepared.claimed.size),
        kv("spamCheck.judgedCount", output.judgedCount),
        kv("spamCheck.retryCount", output.retryCount),
        kv("spamCheck.skippedCount", output.skippedCount),
        kv("spamCheck.blockedCount", output.blockedCount)
      )
      output
    }).recoverWith { case NonFatal(exception) =>
      Future.failed(UseCaseException.Unexpected(exception))
    }
  }

  private def processUser(
      userId: Long,
      targets: Seq[ClaimedTarget],
      now: BusinessDateTime
  )(using LoggingContext): Future[Seq[Outcome]] =
    judgeUser(userId, targets, now).flatMap { outcomes =>
      enqueueNotifications(userId, targets, now).map(_ => outcomes)
    }

  // 通知を積めなくても、保存した判定結果には影響させない
  private def enqueueNotifications(
      userId: Long,
      targets: Seq[ClaimedTarget],
      now: BusinessDateTime
  )(using LoggingContext): Future[Unit] =
    notificationStep
      .enqueue(userId, targets.map(_.id), now)
      .map { count =>
        if (count > 0) info("スパム判定の結果を webhook の通知キューに積みました", kv("userId", userId), kv("webhook.enqueuedCount", count))
      }
      .recover { case NonFatal(exception) =>
        warn("スパム判定の結果を webhook の通知キューに積めませんでした", kv("userId", userId), kv("failureClass", exception.getClass.getName))
      }

  private def judgeUser(
      userId: Long,
      targets: Seq[ClaimedTarget],
      now: BusinessDateTime
  )(using LoggingContext): Future[Seq[Outcome]] =
    loadContextStep.loadCredential(userId).flatMap {
      case CredentialResult.Found(credential) =>
        judgeAll(targets, credential, now)
      case CredentialResult.SettingNotFound =>
        sequentially(targets)(target => finish(target, QueueJobStatus.Skipped, ErrorType.SpamCheckDisabled, now))
      case CredentialResult.DecryptionFailed(cause) =>
        warn("スパム判定の API キーを復号できませんでした", kv("userId", userId), kv("failureClass", cause.getClass.getName))
        sequentially(targets)(target => finish(target, QueueJobStatus.Blocked, ErrorType.ApiKeyUnavailable, now))
    }

  /**
   * ユーザーの対象を順に判定する。API キーやモデルを使えないと分かった時点で、残りは判定せずに終える
   */
  private def judgeAll(
      targets: Seq[ClaimedTarget],
      credential: Credential,
      now: BusinessDateTime
  )(using LoggingContext): Future[Seq[Outcome]] =
    targets
      .foldLeft(Future.successful((Vector.empty[Outcome], Option.empty[String]))) { (previous, target) =>
        previous.flatMap {
          case (outcomes, Some(blockedReason)) =>
            finish(target, QueueJobStatus.Blocked, blockedReason, now).map(outcome => (outcomes :+ outcome, Some(blockedReason)))
          case (outcomes, None) =>
            judgeOne(target, credential, now).map { case (outcome, blockedReason) => (outcomes :+ outcome, blockedReason) }
        }
      }
      .map(_._1)

  private def judgeOne(
      target: ClaimedTarget,
      credential: Credential,
      now: BusinessDateTime
  )(using LoggingContext): Future[(Outcome, Option[String])] =
    loadContextStep.loadInput(target.userId, target.artistReleaseId).flatMap {
      case None =>
        finish(target, QueueJobStatus.Skipped, ErrorType.ReleaseNotFound, now).map(_ -> None)
      case Some(spamCheckInput) =>
        claudeApiClient
          .judgeSpam(credential.apiKey, credential.modelCode, spamCheckInput)
          .flatMap { judgement =>
            queueStep
              .markSucceeded(
                target,
                Judgement(
                  verdict = judgement.verdict.dbValue,
                  shortReason = judgement.shortReason.take(ShortReasonMaxLength),
                  detailReason = judgement.detailReason,
                  modelCode = judgement.modelCode,
                  inputTokens = judgement.inputTokens.toInt,
                  outputTokens = judgement.outputTokens.toInt
                ),
                now
              )
              .map(_ => (Outcome.Judged, None))
          }
          .recoverWith { case NonFatal(exception) =>
            handleFailure(target, exception, now)
          }
    }

  private def handleFailure(
      target: ClaimedTarget,
      exception: Throwable,
      now: BusinessDateTime
  )(using LoggingContext): Future[(Outcome, Option[String])] = {
    warn(
      "スパム判定に失敗しました",
      kv("userReleaseSpamCheckId", target.id),
      kv("spamCheck.attemptCount", target.attemptCount),
      kv("failureClass", exception.getClass.getName)
    )
    exception match {
      case ClaudeApiClientException.InvalidApiKey =>
        finish(target, QueueJobStatus.Blocked, ErrorType.InvalidApiKey, now).map(_ -> Some(ErrorType.InvalidApiKey))
      case ClaudeApiClientException.ModelNotAvailable =>
        finish(target, QueueJobStatus.Blocked, ErrorType.ModelNotAvailable, now).map(_ -> Some(ErrorType.ModelNotAvailable))
      case ClaudeApiClientException.Refused =>
        finish(target, QueueJobStatus.Skipped, ErrorType.Refused, now).map(_ -> None)
      case other =>
        retryOrGiveUp(target, retryableErrorType(other), now).map(_ -> None)
    }
  }

  private def retryOrGiveUp(target: ClaimedTarget, errorType: String, now: BusinessDateTime): Future[Outcome] =
    if (target.attemptCount >= MaxAttempts) {
      finish(target, QueueJobStatus.Skipped, errorType, now)
    } else {
      queueStep.markRetry(target, errorType, now.plus(retryDelay(target.attemptCount)), now).map(_ => Outcome.Retried)
    }

  private def finish(target: ClaimedTarget, status: QueueJobStatus, errorType: String, now: BusinessDateTime): Future[Outcome] =
    queueStep
      .markFinishedWithoutJudgement(target, status, errorType, now)
      .map(_ => if (status == QueueJobStatus.Blocked) Outcome.Blocked else Outcome.Skipped)

  private def sequentially[A, B](values: Seq[A])(f: A => Future[B]): Future[Seq[B]] =
    values.foldLeft(Future.successful(Vector.empty[B])) { (previous, value) =>
      previous.flatMap(results => f(value).map(results :+ _))
    }
}

private object UserReleaseSpamCheckUseCase {
  // 一時的な失敗は、初回を含めて 3 回まで試す
  val MaxAttempts: Int = 3

  // user_release_spam_check.short_reason の長さ
  val ShortReasonMaxLength: Int = 255

  def retryDelay(attemptCount: Int): FiniteDuration = {
    val delay = 1.minute * math.pow(2, (attemptCount - 1).toDouble).toLong
    if (delay > 30.minutes) 30.minutes else delay
  }

  def retryableErrorType(exception: Throwable): String =
    exception match {
      case ClaudeApiClientException.RateLimited => ErrorType.RateLimited
      case ClaudeApiClientException.HttpError(_) => ErrorType.ServerError
      case ClaudeApiClientException.SchemaEnforcementFailed => ErrorType.SchemaEnforcementFailed
      case ClaudeApiClientException.IncompleteOutput(_) => ErrorType.IncompleteOutput
      case ClaudeApiClientException.InvalidOutput(_) => ErrorType.InvalidOutput
      case ClaudeApiClientException.Unavailable(_) => ErrorType.Network
      case _ => ErrorType.Unknown
    }

  enum Outcome {
    case Judged
    case Retried
    case Skipped
    case Blocked
  }

  // user_release_spam_check.last_error_type に保存する値
  object ErrorType {
    val SpamCheckDisabled = "spam_check_disabled"
    val ApiKeyUnavailable = "api_key_unavailable"
    val ReleaseNotFound = "release_not_found"
    val InvalidApiKey = "invalid_api_key"
    val ModelNotAvailable = "model_not_available"
    val Refused = "refused"
    val RateLimited = "rate_limited"
    val ServerError = "server_error"
    val SchemaEnforcementFailed = "schema_enforcement_failed"
    val IncompleteOutput = "incomplete_output"
    val InvalidOutput = "invalid_output"
    val Network = "network"
    val Unknown = "unknown"
  }
}
