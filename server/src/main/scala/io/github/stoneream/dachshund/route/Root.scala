package io.github.stoneream.dachshund.route

import io.github.stoneream.dachshund.controller.{HomeController, JobStatusController, SpamCheckExcludedRestoreController, SpamCheckExcludedShowController, SpamCheckPendingApproveController, SpamCheckPendingExcludeController, SpamCheckPendingShowController, SpamCheckSettingApplyController, SpamCheckSettingDeleteController, SpotifyAuthController, SpotifySearchTrackController, SpotifyTrackDetailController, UserSettingsController, WebhookSettingApplyController, WebhookSettingDeleteController}
import play.api.routing.Router.Routes
import play.api.routing.SimpleRouter
import play.api.routing.sird.*

import com.google.inject.Inject

class Root @Inject() (
    homeController: HomeController,
    spotifyAuthController: SpotifyAuthController,
    userSettingsController: UserSettingsController,
    spamCheckSettingApplyController: SpamCheckSettingApplyController,
    spamCheckSettingDeleteController: SpamCheckSettingDeleteController,
    webhookSettingApplyController: WebhookSettingApplyController,
    webhookSettingDeleteController: WebhookSettingDeleteController,
    spamCheckPendingShowController: SpamCheckPendingShowController,
    spamCheckPendingApproveController: SpamCheckPendingApproveController,
    spamCheckPendingExcludeController: SpamCheckPendingExcludeController,
    spamCheckExcludedShowController: SpamCheckExcludedShowController,
    spamCheckExcludedRestoreController: SpamCheckExcludedRestoreController,
    jobStatusController: JobStatusController,
    spotifySearchTrackController: SpotifySearchTrackController,
    spotifyTrackDetailController: SpotifyTrackDetailController
) extends SimpleRouter {
  override def routes: Routes = {
    case GET(p"/") =>
      homeController.index()
    case GET(p"/job/status") =>
      jobStatusController.index()
    case GET(p"/job/status/$jobName") =>
      jobStatusController.detail(jobName)
    case GET(p"/user-settings") =>
      userSettingsController.index()
    case POST(p"/user-settings") =>
      userSettingsController.save()
    case POST(p"/user-settings/spam-check") =>
      spamCheckSettingApplyController.spamCheckSettingApply()
    case POST(p"/user-settings/spam-check/delete") =>
      spamCheckSettingDeleteController.spamCheckSettingDelete()
    case POST(p"/user-settings/webhook") =>
      webhookSettingApplyController.webhookSettingApply()
    case POST(p"/user-settings/webhook/delete") =>
      webhookSettingDeleteController.webhookSettingDelete()
    case GET(p"/spam-check/pending") =>
      spamCheckPendingShowController.spamCheckPendingShow()
    case POST(p"/spam-check/pending/$spamCheckId/approve") =>
      spamCheckPendingApproveController.spamCheckPendingApprove(spamCheckId)
    case POST(p"/spam-check/pending/$spamCheckId/exclude") =>
      spamCheckPendingExcludeController.spamCheckPendingExclude(spamCheckId)
    case GET(p"/spam-check/excluded") =>
      spamCheckExcludedShowController.spamCheckExcludedShow()
    case POST(p"/spam-check/excluded/$spamCheckId/restore") =>
      spamCheckExcludedRestoreController.spamCheckExcludedRestore(spamCheckId)
    case GET(p"/spotify/auth/login") =>
      spotifyAuthController.login()
    case GET(p"/spotify/search-track") =>
      spotifySearchTrackController.spotifySearchTrack()
    case GET(p"/spotify/track/detail/$trackId") =>
      spotifyTrackDetailController.spotifyTrackDetail(trackId)
    case GET(p"/spotify/auth/callback") =>
      spotifyAuthController.callback()
  }
}
