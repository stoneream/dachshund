package io.github.stoneream.dachshund.infra.db.ex

import io.github.stoneream.dachshund.infra.db.AuditUser
import io.github.stoneream.dachshund.infra.db.generated.ArtistReleaseCreditDbRow
import io.github.stoneream.dachshund.lib.datetime.BusinessDateTime
import io.github.stoneream.dachshund.service.spotify.client.api.spotify_artist_release.model.SpotifyArtistCredit

object ArtistReleaseCreditDbRowSyntax {

  extension (source: ArtistReleaseCreditSource) {
    def toArtistReleaseCreditDbRow: ArtistReleaseCreditDbRow = {
      import DbRowValues.*

      ArtistReleaseCreditDbRow(
        id = source.id,
        artistReleaseId = source.artistReleaseId,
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
    def toArtistReleaseCreditDbRow(artistReleaseId: Long, creditOrder: Int, now: BusinessDateTime): ArtistReleaseCreditDbRow =
      ArtistReleaseCreditSource(
        artistReleaseId = artistReleaseId,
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
      ).toArtistReleaseCreditDbRow
  }
}
