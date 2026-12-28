package io.github.stoneream.dachshund.model

enum SpamCheckVerdict(val dbValue: String) {
  case Spam extends SpamCheckVerdict("SPAM")
  case NotSpam extends SpamCheckVerdict("NOT_SPAM")
  case Unknown extends SpamCheckVerdict("UNKNOWN")
}

object SpamCheckVerdict {
  def fromDbValue(value: String): Option[SpamCheckVerdict] =
    values.find(_.dbValue == value)
}
