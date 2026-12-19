package io.github.stoneream.dachshund.lib.build

import com.google.inject.{Inject, Singleton}

import java.util.Properties
import scala.util.Using

/** ビルド時に `dachshund-build.properties` へ書き込まれたビルド情報を読む。
  *
  * リソースが無い、または値が空の場合は sbt を経由しない起動とみなして `dev` を返す。
  */
object ApplicationBuildInfo {
  private val ResourceName = "/dachshund-build.properties"
  private val VersionPropertyName = "application.version"
  private val DefaultVersion = "dev"

  lazy val version: String = {
    val properties = new Properties()
    val versionOpt = for {
      inputStream <- Option(getClass.getResourceAsStream(ResourceName))
      version <- Using(inputStream) { input =>
        properties.load(input)
        Option(properties.getProperty(VersionPropertyName)).map(_.trim).filter(_.nonEmpty)
      }.toOption.flatten
    } yield version

    versionOpt.getOrElse(DefaultVersion)
  }
}

/** UseCase からビルド情報を参照するための注入可能な窓口。 */
@Singleton
class ApplicationBuildInfoService @Inject() () {
  def version: String = ApplicationBuildInfo.version
}
