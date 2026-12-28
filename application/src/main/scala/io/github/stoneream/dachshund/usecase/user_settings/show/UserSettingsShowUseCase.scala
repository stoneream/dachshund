package io.github.stoneream.dachshund.usecase.user_settings.show

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.generated.{UserPlaylistSettingDbRow, UserSpamCheckSettingDbRow}
import io.github.stoneream.dachshund.infra.db.reader.user_playlist_setting.UserPlaylistSettingReader
import io.github.stoneream.dachshund.infra.db.reader.user_spam_check_setting.UserSpamCheckSettingReader
import io.github.stoneream.dachshund.infra.db.reader.user_webhook_setting.UserWebhookSettingReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.lib.build.ApplicationBuildInfoService
import io.github.stoneream.dachshund.lib.executor.Executors.{DatabaseExecutor, DefaultExecutor}
import io.github.stoneream.dachshund.logging.TraceLogger.LoggingContext
import io.github.stoneream.dachshund.model.WebhookProvider
import io.github.stoneream.dachshund.service.application.spam_check_setting.SpamCheckModelCatalog
import io.github.stoneream.dachshund.usecase.UseCase
import io.github.stoneream.dachshund.usecase.user_settings.UserSettingsManagedPlaylist
import io.github.stoneream.dachshund.usecase.user_settings.show.{UserSettingsShowUseCaseException as UseCaseException, UserSettingsShowUseCaseInput as UseCaseInput, UserSettingsShowUseCaseOutput as UseCaseOutput}

import scala.concurrent.Future

@Singleton
class UserSettingsShowUseCase @Inject() (
    databaseTransaction: DatabaseTransaction,
    userPlaylistSettingReader: UserPlaylistSettingReader,
    userSpamCheckSettingReader: UserSpamCheckSettingReader,
    userWebhookSettingReader: UserWebhookSettingReader,
    applicationBuildInfoService: ApplicationBuildInfoService,
    databaseExecutor: DatabaseExecutor,
    defaultExecutor: DefaultExecutor
) extends UseCase[
      UseCaseInput,
      UseCaseOutput,
      UseCaseException
    ] {
  override def run(input: UseCaseInput)(using LoggingContext): Future[UseCaseOutput] = {
    given DefaultExecutor = defaultExecutor

    for {
      setting <- findPlaylistSetting(input.user.userId)
      spamCheckSetting <- findSpamCheckSetting(input.user.userId)
      webhookProvider <- findWebhookProvider(input.user.userId)
    } yield UseCaseOutput(
      user = UseCaseOutput.ViewUser(input.user.displayName),
      newReleasePlaylistEnabled = setting.exists(_.enabled == 1L),
      playlistName = setting.flatMap(playlistName).getOrElse(UserSettingsManagedPlaylist.BaseName),
      spamCheck = UseCaseOutput.SpamCheckSetting(
        apiKeyRegistered = spamCheckSetting.nonEmpty,
        selectedModelCode = spamCheckSetting.map(_.modelCode).getOrElse(SpamCheckModelCatalog.Default.code),
        modelOptions = SpamCheckModelCatalog.options
      ),
      webhookProvider = webhookProvider,
      applicationVersion = applicationBuildInfoService.version,
      successMessage = input.successMessage,
      errorMessage = input.errorMessage
    )
  }

  private def findPlaylistSetting(userId: Long): Future[Option[UserPlaylistSettingDbRow]] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        userPlaylistSettingReader.find(
          userId = userId,
          playlistUsageType = UserSettingsManagedPlaylist.UsageType
        )
      }
    }(using databaseExecutor)

  private def findSpamCheckSetting(userId: Long): Future[Option[UserSpamCheckSettingDbRow]] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        userSpamCheckSettingReader.find(userId)
      }
    }(using databaseExecutor)

  private def findWebhookProvider(userId: Long): Future[Option[WebhookProvider]] =
    Future {
      databaseTransaction.readOnly(DatabaseRole.Master) { implicit session =>
        userWebhookSettingReader.find(userId).flatMap(row => WebhookProvider.fromDbValue(row.provider))
      }
    }(using databaseExecutor)

  private def playlistName(row: UserPlaylistSettingDbRow): Option[String] =
    Option(row.playlistName).map(_.trim).filter(_.nonEmpty)
}
