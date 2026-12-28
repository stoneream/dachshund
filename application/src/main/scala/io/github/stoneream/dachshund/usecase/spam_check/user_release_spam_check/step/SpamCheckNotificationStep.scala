package io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.step

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.config.ApplicationConfig
import io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check.SpamCheckNotificationSourceReader
import io.github.stoneream.dachshund.infra.db.reader.user_release_spam_check.SpamCheckNotificationSourceReader.ProcessedTarget
import io.github.stoneream.dachshund.infra.db.reader.user_spam_check_setting.UserSpamCheckSettingReader
import io.github.stoneream.dachshund.infra.db.reader.user_webhook_setting.UserWebhookSettingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.UserWebhookNotificationQueueWriter
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.model.{QueueJobStatus, SpamCheckVerdict, WebhookNotificationType}
import io.github.stoneream.dachshund.usecase.spam_check.user_release_spam_check.UserReleaseSpamCheckUseCase.ErrorType

import scala.concurrent.Future

/**
 * スパム判定の結果のうち、ユーザーに知らせるものを webhook の通知キューに積む
 *
 * webhook を登録していないユーザーには積まない。
 */
@Singleton
private[user_release_spam_check] class SpamCheckNotificationStep @Inject() (
    databaseTransaction: DatabaseTransaction,
    sourceReader: SpamCheckNotificationSourceReader,
    userWebhookSettingReader: UserWebhookSettingReader,
    userSpamCheckSettingReader: UserSpamCheckSettingReader,
    queueWriter: UserWebhookNotificationQueueWriter,
    applicationConfig: ApplicationConfig,
    databaseExecutor: DatabaseExecutor
) {
  import SpamCheckNotificationStep.*

  private val appBaseUrl = applicationConfig.webhook.appBaseUrl.trim.stripSuffix("/")

  /**
   * @return 積んだ通知の件数
   */
  def enqueue(userId: Long, targetIds: Seq[Long], now: BusinessDateTime): Future[Int] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        if (userWebhookSettingReader.find(userId).isEmpty) {
          0
        } else {
          val processed = sourceReader.find(userId, targetIds)
          val spamCheckSetting = userSpamCheckSettingReader.find(userId)
          // API キーの問題は、キーまたはモデルを登録し直すまで 1 回だけ知らせる
          val settingKey = spamCheckSetting.map(setting => s"${setting.id}:${setting.lockVersion}").getOrElse("none")
          notifications(processed, settingKey).map { notification =>
            queueWriter.enqueue(userId, notification.notificationType, notification.messageText, notification.dedupeKey, now)
          }.sum
        }
      }
    }(using databaseExecutor)

  private def notifications(processed: Seq[ProcessedTarget], settingKey: String): Seq[Notification] = {
    val pending = processed.filter(target =>
      target.status == QueueJobStatus.Succeeded.dbValue && target.verdict.contains(SpamCheckVerdict.Unknown.dbValue) && !target.hasEvent
    )
    val gaveUp = processed.filter(target => target.status == QueueJobStatus.Skipped.dbValue && GaveUpErrorLabels.contains(target.lastErrorType))
    val blockedErrors = processed.filter(_.status == QueueJobStatus.Blocked.dbValue).map(_.lastErrorType).toSet

    Seq(
      Option.when(pending.nonEmpty)(Notification(WebhookNotificationType.SpamCheckPending, pendingMessage(pending), None)),
      Option.when(gaveUp.nonEmpty)(Notification(WebhookNotificationType.SpamCheckGaveUp, gaveUpMessage(gaveUp), None)),
      Option.when(blockedErrors.contains(InvalidApiKeyError))(
        Notification(WebhookNotificationType.SpamCheckInvalidApiKey, invalidApiKeyMessage, Some(s"spam-check-invalid-api-key:$settingKey"))
      ),
      Option.when(blockedErrors.contains(ModelNotAvailableError))(
        Notification(WebhookNotificationType.SpamCheckModelNotAvailable, modelNotAvailableMessage, Some(s"spam-check-model-not-available:$settingKey"))
      )
    ).flatten
  }

  private def pendingMessage(pending: Seq[ProcessedTarget]): String = {
    val lines = Seq.newBuilder[String]
    lines += s"スパム判定で、スパムかどうかを判断できなかったリリースが ${pending.size} 件あります。playlist には追加していません。"
    pageUrl("/spam-check/pending").foreach(url => lines += s"保留中画面: $url")
    pending.take(MaxListedReleases).foreach { target =>
      lines += ""
      lines += s"${target.sourceArtistName} / ${target.releaseName}"
      if (target.shortReason.nonEmpty) lines += s"理由: ${target.shortReason}"
      if (target.spotifyUrl.nonEmpty) lines += target.spotifyUrl
    }
    if (pending.size > MaxListedReleases) {
      lines += ""
      lines += s"ほか ${pending.size - MaxListedReleases} 件"
    }
    lines.result().mkString("\n")
  }

  private def gaveUpMessage(gaveUp: Seq[ProcessedTarget]): String = {
    val causes = gaveUp
      .groupBy(_.lastErrorType)
      .toSeq
      .sortBy { case (errorType, targets) => (-targets.size, errorType) }
      .map { case (errorType, targets) => s"${GaveUpErrorLabels(errorType)} ${targets.size} 件" }
      .mkString("、")
    s"スパム判定に失敗し続けたため、${gaveUp.size} 件のリリースを判定せずに新着リリースとして通知しました。\n原因: $causes"
  }

  private def invalidApiKeyMessage: String =
    (Seq(
      "スパム判定に使う Anthropic の API キーが認証エラーになりました。キーを登録し直すまで、新着リリースは判定せずに通知します。"
    ) ++ pageUrl("/user-settings").map(url => s"設定画面: $url")).mkString("\n")

  private def modelNotAvailableMessage: String =
    (Seq(
      "スパム判定に選んだモデルを、登録した API キーでは使えませんでした。モデルを変更するまで、新着リリースは判定せずに通知します。"
    ) ++ pageUrl("/user-settings").map(url => s"設定画面: $url")).mkString("\n")

  private def pageUrl(path: String): Option[String] =
    Option.when(appBaseUrl.nonEmpty)(s"$appBaseUrl$path")
}

private object SpamCheckNotificationStep {
  // Discord の本文の上限に収まるよう、通知に載せるリリースの件数を制限する
  val MaxListedReleases: Int = 10

  val InvalidApiKeyError: String = ErrorType.InvalidApiKey
  val ModelNotAvailableError: String = ErrorType.ModelNotAvailable

  // 再試行の上限に達して判定せずに終えた場合の last_error_type と、通知に載せる説明
  val GaveUpErrorLabels: Map[String, String] = Map(
    ErrorType.RateLimited -> "API の利用制限",
    ErrorType.ServerError -> "API のエラー",
    ErrorType.SchemaEnforcementFailed -> "判定結果の形式の不備",
    ErrorType.IncompleteOutput -> "判定結果の途切れ",
    ErrorType.InvalidOutput -> "判定結果の形式の不備",
    ErrorType.Network -> "接続の失敗",
    ErrorType.Unknown -> "原因不明の失敗"
  )

  final case class Notification(
      notificationType: WebhookNotificationType,
      messageText: String,
      dedupeKey: Option[String]
  )
}
