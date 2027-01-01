package me.kright.prostor.acoustics

import org.scalatest.funsuite.AnyFunSuite

import java.net.URL
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.security.MessageDigest
import java.util.HexFormat
import scala.jdk.CollectionConverters.*
import scala.util.Using

class PhononNativesSuite extends AnyFunSuite {
  for ((system, library, sum) <- Seq(
    ("linux", "libphonon.so", "c15a37f982c6e1cf999fdce09f8d51f64999b72bfcffadf73812c097bb365e34"),
    ("windows", "phonon.dll", "4d61a9cff630cdb277746599838f0d6efef209edfa0d8f9c0a7dcc330447f7cc"),
  )) {
    test(s"the library for $system is to the bit what was tested as ${PhononLibrary.build}") {
      val Seq(resource) = resources(s"$system/x64/me/kright/prostor/acoustics/$library"): @unchecked
      val found = MessageDigest.getInstance("SHA-256").nn.digest(bytesOf(resource))
      assert((PhononLibrary.build, HexFormat.of().nn.formatHex(found)) == ("4.8.1-7", sum), "another library has another number of the build")
    }

    test(s"the licences of what is in that for $system are beside it, and nothing of Intel or MySOFA is in it") {
      val folder = s"META-INF/licenses/prostor-acoustics-natives-$system"
      val named = """`([^`/]+\.txt|COPYING[^`]*)`""".r.findAllMatchIn(textOf(resources(s"$folder/LICENCES.md").head)).map(_.group(1).nn).toSet
      val ofOtherSystem = if (system == "linux") Set("gcc.txt", "mingw-w64.txt") else Set("COPYING3", "COPYING.RUNTIME")
      assert(named.size > ofOtherSystem.size)
      for (text <- named -- ofOtherSystem) assert(resources(s"$folder/$text").size == 1, text)
      val sources = textOf(resources(s"$folder/sources.txt").head)
      for (absent <- Seq("ipp.h", "mkl", "embree3", "mysofa.h", "radeonrays.h")) assert(!sources.contains(absent), absent)
    }
  }

  private def resources(path: String): Seq[URL] = getClass.getClassLoader.nn.getResources(path).nn.asScala.toSeq

  private def textOf(resource: URL): String = String(bytesOf(resource), ISO_8859_1)

  private def bytesOf(resource: URL): Array[Byte] = Using.resource(resource.openStream().nn)(_.readAllBytes().nn)
}
