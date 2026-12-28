package io.github.stoneream.dachshund.usecase.common

import java.time.{LocalDate, YearMonth}

/**
 * トップページの新着リリース一覧と、同じ構成で表示する一覧(保留中画面など)で使うリリースの並び
 */
object NewReleaseList {
  final case class Month(
      releaseMonth: YearMonth,
      releaseDays: Seq[Day]
  )

  final case class Day(
      releaseDate: LocalDate,
      releases: Seq[Release]
  )

  final case class Release(
      artistReleaseId: Long,
      releaseName: String,
      releaseType: String,
      labelName: Option[String],
      spotifyUrl: String,
      primaryImageUrl: String,
      sourceArtistName: String
  )

  /**
   * リリースをリリース月、リリース日ごとにまとめ、新しい順に並べる。同じ日のリリースは渡された順を保つ
   */
  def group(releases: Seq[(LocalDate, Release)]): Seq[Month] =
    releases
      .groupBy { case (releaseDate, _) => releaseDate }
      .toSeq
      .sortWith { case ((left, _), (right, _)) => left.isAfter(right) }
      .map { case (releaseDate, dayReleases) => Day(releaseDate, dayReleases.map(_._2)) }
      .groupBy(day => YearMonth.from(day.releaseDate))
      .toSeq
      .sortWith { case ((left, _), (right, _)) => left.isAfter(right) }
      .map { case (releaseMonth, days) =>
        Month(releaseMonth, days.sortWith((left, right) => left.releaseDate.isAfter(right.releaseDate)))
      }
}
