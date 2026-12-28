package io.github.stoneream.dachshund.handler.spam_check.pending

import play.api.libs.typedmap.TypedKey
import play.api.mvc.{Result, Results}

object SpamCheckPendingRequest {
  val SpamCheckId: TypedKey[String] = TypedKey("spamCheckId")

  def parseSpamCheckId(value: String): Long = {
    val id = value.toLong
    require(id > 0)
    id
  }

  def redirectToPending(flash: (String, String)): Result =
    Results.SeeOther("/spam-check/pending").flashing(flash)
}
