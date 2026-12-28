package io.github.stoneream.dachshund.daemon.handler.webhook.user_webhook_notification_delivery

import com.google.inject.AbstractModule
import io.github.stoneream.dachshund.daemon.test.DaemonHandlerDatabaseSpecSupport
import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.ex.UserDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.UserSource
import io.github.stoneream.dachshund.infra.db.transaction.DatabaseRole
import io.github.stoneream.dachshund.infra.db.writer.{SpotifyUserWriter, UserWebhookNotificationQueueWriter, UserWebhookSettingWriter}
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.encrypt.webhook.WebhookUrlEncryptor
import io.github.stoneream.dachshund.lib.executor.Executors.IoDispatcher
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.{WebhookNotificationType, WebhookProvider}
import io.github.stoneream.dachshund.service.webhook.{WebhookClient, WebhookClientException}
import org.scalatest.featurespec.AnyFeatureSpec
import scalikejdbc.*

import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.duration.*
import scala.concurrent.{ExecutionContext, Future}
import scala.jdk.CollectionConverters.*

class UserWebhookNotificationDeliveryHandlerSpec extends AnyFeatureSpec with DaemonHandlerDatabaseSpecSupport {
  private given LoggingContext = LoggingContext("user-webhook-notification-delivery-handler-spec")

  private val fixedNow = BusinessDateTime.from("2026-12-28T12:00:00+09:00")

  private val userWriter = new SpotifyUserWriter
  private val settingWriter = new UserWebhookSettingWriter
  private val queueWriter = new UserWebhookNotificationQueueWriter
  private lazy val encryptor = new WebhookUrlEncryptor(testApplicationConfig)

  Feature("webhook の通知の送信ジョブ") {
    Scenario("登録した webhook に通知を送り、webhook を登録していないユーザーの通知は送らずに終える") {
      val client = new RecordingWebhookClient(_ => Future.unit)
      val userId = databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUser("user-a")
        writeWebhook(userId, WebhookProvider.Slack, "https://hooks.slack.com/services/T000/B000/secret")
        enqueue(userId, "保留中のリリースがあります")
        enqueue(writeUser("user-b"), "送らない通知")
        userId
      }

      unsafeRun(createHandler(client).handle())

      assert(client.calls.asScala.toSeq == Seq(Call(WebhookProvider.Slack, "https://hooks.slack.com/services/T000/B000/secret", "保留中のリリースがあります")))
      assert(queueRows().map(row => (row.userId == userId, row.status, row.attemptCount, row.lastErrorType)) == Seq(
        (true, "SUCCEEDED", 1, ""),
        (false, "SKIPPED", 1, "webhook_not_registered")
      ))
    }

    Scenario("送信先が受け付けなかった通知は、再送せずに失敗として終える") {
      val client = new RecordingWebhookClient(_ => Future.failed(WebhookClientException.Rejected(404)))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUser("user-c")
        writeWebhook(userId, WebhookProvider.Discord, "https://discord.com/api/webhooks/1/deleted")
        enqueue(userId, "通知")
      }

      unsafeRun(createHandler(client).handle())

      assert(queueRows().map(row => (row.status, row.attemptCount, row.lastErrorType)) == Seq(("FAILED", 1, "rejected")))
    }

    Scenario("一時的な失敗は後で再送し、試行回数の上限に達したら失敗として終える") {
      val client = new RecordingWebhookClient(_ => Future.failed(WebhookClientException.Unavailable("java.net.ConnectException")))
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val userId = writeUser("user-d")
        writeWebhook(userId, WebhookProvider.Discord, "https://discord.com/api/webhooks/1/token")
        enqueue(userId, "通知")
      }

      unsafeRun(createHandler(client).handle())

      assert(queueRows().map(row => (row.status, row.attemptCount, row.lastErrorType)) == Seq(("SCHEDULED", 1, "network")))
      assert(queueRows().map(_.nextAttemptAt) == Seq(fixedNow.plus(1.minute).toLocalDateTime))

      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        sql"update user_webhook_notification_queue set attempt_count = 2, next_attempt_at = ${fixedNow.toLocalDateTime}".update.apply()
      }
      unsafeRun(createHandler(client).handle())

      assert(queueRows().map(row => (row.status, row.attemptCount, row.lastErrorType)) == Seq(("FAILED", 3, "network")))
    }
  }

  private final case class Call(provider: WebhookProvider, url: String, text: String)

  private final class RecordingWebhookClient(respond: String => Future[Unit]) extends WebhookClient(testApplicationConfig, directIoDispatcher) {
    val calls = new ConcurrentLinkedQueue[Call]()

    override def send(provider: WebhookProvider, url: String, text: String)(using LoggingContext): Future[Unit] = {
      calls.add(Call(provider, url, text))
      respond(text)
    }
  }

  private object directIoDispatcher extends IoDispatcher {
    override def execute(runnable: Runnable): Unit = runnable.run()
    override def reportFailure(cause: Throwable): Unit = ExecutionContext.global.reportFailure(cause)
  }

  private def createHandler(client: WebhookClient): UserWebhookNotificationDeliveryHandler = {
    val module = new AbstractModule {
      override def configure(): Unit =
        bind(classOf[WebhookClient]).toInstance(client)
    }
    createInjector(fixedNow, module).getInstance(classOf[UserWebhookNotificationDeliveryHandler])
  }

  private def writeUser(userName: String)(using DBSession): Long =
    userWriter.write(
      UserSource(
        userName = userName,
        displayName = userName,
        timeZone = "Asia/Tokyo",
        enabled = 1L,
        createdAt = fixedNow,
        updatedAt = fixedNow,
        deletedAt = None,
        createdUser = AuditUser.System,
        updatedUser = AuditUser.System,
        deletedUser = AuditUser.Empty,
        deleted = 0L,
        lockVersion = 0L
      ).toUserDbRow
    )

  private def writeWebhook(userId: Long, provider: WebhookProvider, url: String)(using DBSession): Unit = {
    settingWriter.upsert(userId, provider, encryptor.encrypt(url, WebhookUrlEncryptor.aad(userId, encryptor.keyVersion)), fixedNow)
    ()
  }

  private def enqueue(userId: Long, text: String)(using DBSession): Unit = {
    queueWriter.enqueue(userId, WebhookNotificationType.SpamCheckPending, text, dedupeKey = None, fixedNow.minus(1.minute))
    ()
  }

  private final case class QueueRow(userId: Long, status: String, attemptCount: Int, lastErrorType: String, nextAttemptAt: java.time.LocalDateTime)

  private def queueRows(): Seq[QueueRow] =
    databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
      sql"select user_id, status, attempt_count, last_error_type, next_attempt_at from user_webhook_notification_queue order by id asc"
        .map(rs => QueueRow(rs.long("user_id"), rs.string("status"), rs.int("attempt_count"), rs.string("last_error_type"), rs.localDateTime("next_attempt_at")))
        .list
        .apply()
    }
}
