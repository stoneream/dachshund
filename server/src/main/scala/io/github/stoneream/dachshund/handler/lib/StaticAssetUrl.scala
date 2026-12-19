package io.github.stoneream.dachshund.handler.lib

import io.github.stoneream.dachshund.lib.build.ApplicationBuildInfo
import play.api.mvc.Call

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object StaticAssetUrl {
  private lazy val encodedAssetVersion: String =
    URLEncoder.encode(ApplicationBuildInfo.version, StandardCharsets.UTF_8)

  def versioned(call: Call): String = {
    val separator = if (call.url.contains("?")) "&" else "?"
    s"${call.url}${separator}v=$encodedAssetVersion"
  }
}
