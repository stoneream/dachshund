package io.github.stoneream.dachshund.handler.spam_check

import play.api.libs.typedmap.TypedKey
import play.api.mvc.{Result, Results}

/**
 * 保留中画面と除外履歴画面の操作で共通に使う値
 */
object SpamCheckReviewRequest {
  val SpamCheckId: TypedKey[String] = TypedKey("spamCheckId")

  def parseSpamCheckId(value: String): Long = {
    val id = value.toLong
    require(id > 0)
    id
  }

  def redirectToPending(flash: (String, String)): Result =
    Results.SeeOther("/spam-check/pending").flashing(flash)

  def redirectToExcluded(flash: (String, String)): Result =
    Results.SeeOther("/spam-check/excluded").flashing(flash)
}
