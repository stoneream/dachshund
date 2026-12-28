package io.github.stoneream.dachshund.usecase.webhook.user_webhook_notification_delivery

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.reader.user_webhook_notification_queue.UserWebhookNotificationQueueReader
import io.github.stoneream.dachshund.infra.db.reader.user_webhook_notification_queue.UserWebhookNotificationQueueReader.ClaimedNotification
import io.github.stoneream.dachshund.infra.db.reader.user_webhook_setting.UserWebhookSettingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserWebhookNotificationQueueWriter
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.encrypt.webhook.{EncryptedWebhookUrl, WebhookUrlEncryptor}
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.{QueueJobStatus, WebhookProvider}
import io.github.stoneream.dachshund.service.webhook.{WebhookClient, WebhookClientException}
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.webhook.user_webhook_notification_delivery.{UserWebhookNotificationDeliveryUseCaseException as UseCaseException, UserWebhookNotificationDeliveryUseCaseInput as UseCaseInput, UserWebhookNotificationDeliveryUseCaseOutput as UseCaseOutput}

import java.util.UUID
import scala.concurrent.Future
import scala.concurrent.duration.*
import scala.util.Try
import scala.util.control.NonFatal

/**
 * webhook の通知キューから通知を取り出し、ユーザーが登録した Discord または Slack に送る
 *
 * 送信の失敗は、playlist への追加と保留には影響させない。URL はログに出力しない。
 */
@Singleton
class UserWebhookNotificationDeliveryUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    queueReader: UserWebhookNotificationQueueReader,
    queueWriter: UserWebhookNotificationQueueWriter,
    userWebhookSettingReader: UserWebhookSettingReader,
    webhookUrlEncryptor: WebhookUrlEncryptor,
    webhookClient: WebhookClient,
    databaseExecutor: DatabaseExecutor,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ]
    with TraceLogger {
  import UserWebhookNotificationDeliveryUseCase.*

  private given DefaultExecutor = defaultExecutor

  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] = {
    val lockToken = UUID.randomUUID().toString
    (for {
      claimed <- claim(input, lockToken)
      outcomes <- sequentially(claimed)(notification => deliver(notification, input.now))
    } yield {
      val output = UseCaseOutput(
        sentCount = outcomes.count(_ == Outcome.Sent),
        retryCount = outcomes.count(_ == Outcome.Retried),
        failedCount = outcomes.count(_ == Outcome.Failed),
        skippedCount = outcomes.count(_ == Outcome.Skipped)
      )
      info(
        "webhook の通知を送信しました",
        kv("webhook.claimedCount", claimed.size),
        kv("webhook.sentCount", output.sentCount),
        kv("webhook.retryCount", output.retryCount),
        kv("webhook.failedCount", output.failedCount),
        kv("webhook.skippedCount", output.skippedCount)
      )
      output
    }).recoverWith { case NonFatal(exception) =>
      Future.failed(UseCaseException.Unexpected(exception))
    }
  }

  private def claim(input: UseCaseInput, lockToken: String): Future[Seq[ClaimedNotification]] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        queueWriter.recoverStaleProcessing(input.now)
        queueReader.claimDue(input.now, input.batchSize, lockToken, input.now.plus(input.processingLease))
      }
    }(using databaseExecutor)

  private def deliver(notification: ClaimedNotification, now: BusinessDateTime)(using LoggingContext): Future[Outcome] =
    loadDestination(notification.userId).flatMap {
      case Destination.NotRegistered =>
        finish(notification, QueueJobStatus.Skipped, ErrorType.WebhookNotRegistered, now)
      case Destination.Unavailable(cause) =>
        warn("webhook の URL を復号できませんでした", kv("userId", notification.userId), kv("failureClass", cause.getClass.getName))
        finish(notification, QueueJobStatus.Failed, ErrorType.UrlUnavailable, now)
      case Destination.Found(provider, url) =>
        webhookClient
          .send(provider, url, notification.messageText)
          .flatMap(_ => write(queueWriter.markSucceeded(notification.id, notification.lockToken, now)(using _)).map(_ => Outcome.Sent))
          .recoverWith { case NonFatal(exception) =>
            handleFailure(notification, exception, now)
          }
    }

  private def handleFailure(notification: ClaimedNotification, exception: Throwable, now: BusinessDateTime)(using LoggingContext): Future[Outcome] = {
    warn(
      "webhook の通知を送信できませんでした",
      kv("userWebhookNotificationQueueId", notification.id),
      kv("webhook.attemptCount", notification.attemptCount),
      kv("failureClass", exception.getClass.getName)
    )
    exception match {
      case WebhookClientException.Rejected(_) =>
        finish(notification, QueueJobStatus.Failed, ErrorType.Rejected, now)
      case WebhookClientException.InvalidUrl =>
        finish(notification, QueueJobStatus.Failed, ErrorType.InvalidUrl, now)
      case other =>
        val errorType = other match {
          case WebhookClientException.RateLimited(_) => ErrorType.RateLimited
          case WebhookClientException.HttpError(_) => ErrorType.ServerError
          case WebhookClientException.Unavailable(_) => ErrorType.Network
          case _ => ErrorType.Unknown
        }
        if (notification.attemptCount >= MaxAttempts) {
          finish(notification, QueueJobStatus.Failed, errorType, now)
        } else {
          write(queueWriter.markRetry(notification.id, notification.lockToken, errorType, now.plus(retryDelay(notification.attemptCount)), now)(using _))
            .map(_ => Outcome.Retried)
        }
    }
  }

  private def loadDestination(userId: Long): Future[Destination] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        userWebhookSettingReader.find(userId)
      } match {
        case None =>
          Destination.NotRegistered
        case Some(row) =>
          Try {
            val provider = WebhookProvider.fromDbValue(row.provider).getOrElse(throw IllegalStateException("Unknown webhook provider"))
            val url = webhookUrlEncryptor.decrypt(
              EncryptedWebhookUrl(row.webhookUrlCipher, row.webhookUrlNonce, row.webhookUrlTag, row.encryptionAlgorithm, row.encryptionKeyVersion),
              WebhookUrlEncryptor.aad(userId, row.encryptionKeyVersion)
            )
            Destination.Found(provider, url)
          }.fold(cause => Destination.Unavailable(cause), identity)
      }
    }(using databaseExecutor)

  private def finish(notification: ClaimedNotification, status: QueueJobStatus, errorType: String, now: BusinessDateTime): Future[Outcome] =
    write(queueWriter.markFinished(notification.id, notification.lockToken, status, errorType, now)(using _)).map { _ =>
      if (status == QueueJobStatus.Skipped) Outcome.Skipped else Outcome.Failed
    }

  private def write(update: scalikejdbc.DBSession => Int): Future[Unit] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master)(update)
      ()
    }(using databaseExecutor)

  private def sequentially[A, B](values: Seq[A])(f: A => Future[B]): Future[Seq[B]] =
    values.foldLeft(Future.successful(Vector.empty[B])) { (previous, value) =>
      previous.flatMap(results => f(value).map(results :+ _))
    }
}

private object UserWebhookNotificationDeliveryUseCase {
  // 一時的な失敗は、初回を含めて 3 回まで試す
  val MaxAttempts: Int = 3

  def retryDelay(attemptCount: Int): FiniteDuration = {
    val delay = 1.minute * math.pow(2, (attemptCount - 1).toDouble).toLong
    if (delay > 30.minutes) 30.minutes else delay
  }

  enum Destination {
    case Found(provider: WebhookProvider, url: String)
    case NotRegistered
    case Unavailable(cause: Throwable)
  }

  enum Outcome {
    case Sent
    case Retried
    case Failed
    case Skipped
  }

  // user_webhook_notification_queue.last_error_type に保存する値
  object ErrorType {
    val WebhookNotRegistered = "webhook_not_registered"
    val UrlUnavailable = "url_unavailable"
    val Rejected = "rejected"
    val InvalidUrl = "invalid_url"
    val RateLimited = "rate_limited"
    val ServerError = "server_error"
    val Network = "network"
    val Unknown = "unknown"
  }
}
