package io.github.stoneream.dachshund.infra.db.ex

import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.generated.ReleaseTrackCreditDbRow
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model.SpotifyArtistCredit

object ReleaseTrackCreditDbRowSyntax {

  extension (source: ReleaseTrackCreditSource) {
    def toReleaseTrackCreditDbRow: ReleaseTrackCreditDbRow = {
      import DbRowValues.*

      ReleaseTrackCreditDbRow(
        id = source.id,
        releaseTrackId = source.releaseTrackId,
        creditOrder = source.creditOrder,
        spotifyArtistCode = source.spotifyArtistCode,
        artistName = source.artistName,
        createdAt = source.createdAt.dbDateTime,
        updatedAt = source.updatedAt.dbDateTime,
        deletedAt = source.deletedAt.dbDateTime,
        createdUser = source.createdUser.dbAuditUser,
        updatedUser = source.updatedUser.dbAuditUser,
        deletedUser = source.deletedUser.dbAuditUser,
        deleted = source.deleted,
        lockVersion = source.lockVersion
      )
    }
  }

  extension (credit: SpotifyArtistCredit) {
    def toReleaseTrackCreditDbRow(releaseTrackId: Long, creditOrder: Int, now: BusinessDateTime): ReleaseTrackCreditDbRow =
      ReleaseTrackCreditSource(
        releaseTrackId = releaseTrackId,
        creditOrder = creditOrder,
        spotifyArtistCode = credit.spotifyArtistCode,
        artistName = credit.artistName,
        createdAt = now,
        updatedAt = now,
        deletedAt = Option.empty,
        createdUser = AuditUser.System,
        updatedUser = AuditUser.System,
        deletedUser = AuditUser.Empty,
        deleted = 0L,
        lockVersion = 0L
      ).toReleaseTrackCreditDbRow
  }
}
