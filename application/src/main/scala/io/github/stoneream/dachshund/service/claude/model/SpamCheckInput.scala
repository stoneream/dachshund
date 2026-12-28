package io.github.stoneream.dachshund.service.claude.model

/**
 * スパム判定でモデルに渡すリリースの情報
 *
 * @param followedArtistName ユーザーがフォローしているアーティストの名前
 * @param pastReleases 同じアーティストの過去のリリース。新しいものから並べる
 */
final case class SpamCheckInput(
    followedArtistName: String,
    release: SpamCheckInput.Release,
    tracks: Seq[SpamCheckInput.Track],
    pastReleases: Seq[SpamCheckInput.Release]
)

object SpamCheckInput {
  final case class Release(
      name: String,
      releaseType: String,
      releaseDate: String,
      labelName: Option[String],
      copyrightsJson: Option[String],
      credits: Seq[String]
  )

  final case class Track(
      discNumber: Int,
      trackNumber: Int,
      name: String,
      credits: Seq[String]
  )
}
