package io.github.stoneream.dachshund.model

/**
 * 保留中画面でユーザーが選んだ扱い
 */
enum SpamCheckUserDecision(val dbValue: String) {
  case AddToPlaylist extends SpamCheckUserDecision("ADD_TO_PLAYLIST")
  case Exclude extends SpamCheckUserDecision("EXCLUDE")
}

object SpamCheckUserDecision {
  def fromDbValue(value: String): Option[SpamCheckUserDecision] =
    values.find(_.dbValue == value)
}
