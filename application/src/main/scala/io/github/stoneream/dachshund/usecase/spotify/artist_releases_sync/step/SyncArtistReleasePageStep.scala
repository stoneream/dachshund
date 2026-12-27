package io.github.stoneream.dachshund.usecase.spotify.artist_releases_sync.step

import com.google.inject.{Inject, Singleton}
import io.github.stoneream.dachshund.infra.db.ex.ArtistReleaseCreditDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.ArtistReleaseDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.ReleaseTrackCreditDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.ex.ReleaseTrackDbRowSyntax.*
import io.github.stoneream.dachshund.infra.db.reader.artist_releases_sync.ArtistReleasesReader
import io.github.stoneream.dachshund.infra.db.transaction.{DatabaseRole, DatabaseTransaction}
import io.github.stoneream.dachshund.infra.db.writer.ArtistReleasesWriter
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.lib.executor.Executors.DatabaseExecutor
import io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model.{SpotifyArtistRelease, SpotifyReleaseTrack}
import io.github.stoneream.dachshund.usecase.spotify.artist_releases_sync.context.ArtistReleasePageSyncResult
import scalikejdbc.DBSession

import scala.concurrent.Future

private enum SaveResult {
  case Created(trackCount: Int)
  case CreditsBackfilled
  case Skipped
}

@Singleton
private[artist_releases_sync] class SyncArtistReleasePageStep @Inject() (
    databaseTransaction: DatabaseTransaction,
    artistReleasesReader: ArtistReleasesReader,
    artistReleasesWriter: ArtistReleasesWriter,
    databaseExecutor: DatabaseExecutor
) {
  def run(
      releases: Seq[SpotifyArtistRelease],
      now: BusinessDateTime
  ): Future[ArtistReleasePageSyncResult] =
    Future {
      databaseTransaction.localTx(DatabaseRole.Master) { implicit session =>
        val results = releases.map(saveRelease(_, now))
        val createdTrackCounts = results.collect { case SaveResult.Created(trackCount) => trackCount }
        ArtistReleasePageSyncResult(
          releaseCount = createdTrackCounts.size,
          trackCount = createdTrackCounts.sum,
          creditBackfilledReleaseCount = results.count(_ == SaveResult.CreditsBackfilled)
        )
      }
    }(using databaseExecutor)

  private def saveRelease(
      release: SpotifyArtistRelease,
      now: BusinessDateTime
  )(using DBSession): SaveResult =
    artistReleasesReader.findIdBySpotifyReleaseCode(release.spotifyReleaseCode) match {
      case Some(artistReleaseId) =>
        backfillCredits(artistReleaseId, release, now)
      case None =>
        val artistReleaseId = writeRelease(release, now)
        writeTracks(artistReleaseId, release, now)
        SaveResult.Created(release.tracks.size)
    }

  /**
   * 名義を保存する前に保存したリリースへ、リリースと曲の名義だけを追加する
   *
   * リリースと曲の行は更新しない。保存済みの曲と Spotify ID が一致しない曲の名義は保存しない。
   */
  private def backfillCredits(
      artistReleaseId: Long,
      release: SpotifyArtistRelease,
      now: BusinessDateTime
  )(using DBSession): SaveResult =
    if (release.credits.isEmpty || artistReleasesReader.hasCredits(artistReleaseId)) {
      SaveResult.Skipped
    } else {
      writeReleaseCredits(artistReleaseId, release, now)
      val releaseTrackIds = artistReleasesReader.findReleaseTrackIds(artistReleaseId)
      release.tracks.foreach { track =>
        releaseTrackIds.get(track.spotifyTrackCode).foreach { releaseTrackId =>
          writeTrackCredits(releaseTrackId, track, now)
        }
      }
      SaveResult.CreditsBackfilled
    }

  private def writeRelease(
      release: SpotifyArtistRelease,
      now: BusinessDateTime
  )(using DBSession): Long = {
    val artistReleaseId = artistReleasesWriter.write(
      release.toArtistReleaseDbRow(now)
    )
    writeReleaseCredits(artistReleaseId, release, now)
    artistReleaseId
  }

  private def writeReleaseCredits(
      artistReleaseId: Long,
      release: SpotifyArtistRelease,
      now: BusinessDateTime
  )(using DBSession): Unit =
    release.credits.zipWithIndex.foreach { case (credit, index) =>
      artistReleasesWriter.writeArtistReleaseCredit(
        credit.toArtistReleaseCreditDbRow(artistReleaseId, creditOrder = index + 1, now)
      )
    }

  private def writeTrackCredits(
      releaseTrackId: Long,
      track: SpotifyReleaseTrack,
      now: BusinessDateTime
  )(using DBSession): Unit =
    track.credits.zipWithIndex.foreach { case (credit, index) =>
      artistReleasesWriter.writeReleaseTrackCredit(
        credit.toReleaseTrackCreditDbRow(releaseTrackId, creditOrder = index + 1, now)
      )
    }

  private def writeTracks(
      artistReleaseId: Long,
      release: SpotifyArtistRelease,
      now: BusinessDateTime
  )(using DBSession): Unit =
    release.tracks.foreach { track =>
      val releaseTrackId = artistReleasesWriter.writeReleaseTrack(
        track.toReleaseTrackDbRow(artistReleaseId, now)
      )
      writeTrackCredits(releaseTrackId, track, now)
    }
}
