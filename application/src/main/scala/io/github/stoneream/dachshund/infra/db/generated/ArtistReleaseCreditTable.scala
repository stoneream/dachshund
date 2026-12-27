package io.github.stoneream.dachshund.infra.db.generated

import scalikejdbc.WrappedResultSet

object ArtistReleaseCreditTable {
  val Name = "artist_release_credit"

  object Columns {
    val Id = "id"
    val ArtistReleaseId = "artist_release_id"
    val CreditOrder = "credit_order"
    val SpotifyArtistCode = "spotify_artist_code"
    val ArtistName = "artist_name"
    val CreatedAt = "created_at"
    val UpdatedAt = "updated_at"
    val DeletedAt = "deleted_at"
    val CreatedUser = "created_user"
    val UpdatedUser = "updated_user"
    val DeletedUser = "deleted_user"
    val Deleted = "deleted"
    val LockVersion = "lock_version"

    val All: Seq[String] = Seq(
      Id,
      ArtistReleaseId,
      CreditOrder,
      SpotifyArtistCode,
      ArtistName,
      CreatedAt,
      UpdatedAt,
      DeletedAt,
      CreatedUser,
      UpdatedUser,
      DeletedUser,
      Deleted,
      LockVersion
    )
  }

  val InsertAuditColumnNames: Seq[String] = Seq(Columns.CreatedAt, Columns.CreatedUser)
  val UpdateAuditColumnNames: Seq[String] = Seq(Columns.UpdatedAt, Columns.UpdatedUser, Columns.LockVersion)
  val DeleteAuditColumnNames: Seq[String] = Seq(Columns.DeletedAt, Columns.DeletedUser, Columns.Deleted)

  def map(rs: WrappedResultSet): ArtistReleaseCreditDbRow =
    ArtistReleaseCreditDbRow(
      id = rs.long(Columns.Id),
      artistReleaseId = rs.long(Columns.ArtistReleaseId),
      creditOrder = rs.int(Columns.CreditOrder),
      spotifyArtistCode = rs.string(Columns.SpotifyArtistCode),
      artistName = rs.string(Columns.ArtistName),
      createdAt = rs.localDateTime(Columns.CreatedAt),
      updatedAt = rs.localDateTime(Columns.UpdatedAt),
      deletedAt = rs.localDateTimeOpt(Columns.DeletedAt),
      createdUser = rs.string(Columns.CreatedUser),
      updatedUser = rs.string(Columns.UpdatedUser),
      deletedUser = rs.string(Columns.DeletedUser),
      deleted = rs.long(Columns.Deleted),
      lockVersion = rs.long(Columns.LockVersion)
    )
}
