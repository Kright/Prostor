package me.kright.prostor.importer

import me.kright.prostor.natives.KtxNatives
import org.lwjgl.util.ktx.KTX
import org.scalatest.funsuite.AnyFunSuite

import java.io.ByteArrayOutputStream
import java.net.URL
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import scala.jdk.CollectionConverters.*
import scala.util.Using

class KtxNativesSuite extends AnyFunSuite {
  for ((system, library, sum) <- Seq(
    ("linux", "libktx.so", "fabab4ee47dbe00df9724b0b86ebdf85b797666c969db685ff046314da64d7ba"),
    ("windows", "ktx.dll", "ddc7b6e3dbb1d7472180aaf0578eb907618b4f5b099bd949aa1c8bcc8024b31c"),
  )) {
    val path = s"$system/x64/org/lwjgl/ktx/$library"

    test(s"for $system there is one libktx, and it is ours, without the decoder of Ericsson") {
      val Seq(found) = resources(path): @unchecked
      assert(found.toString.contains(s"prostor-ktx-natives-$system"))
      assert(!textOf(found).contains("decompressBlockETC2"))
    }

    test(s"the libktx for $system is to the bit what was tested as ${KtxNatives.build}") {
      val found = MessageDigest.getInstance("SHA-256").nn.digest(bytesOf(resources(path).head))
      assert((KtxNatives.build, HexFormat.of().nn.formatHex(found)) == ("5.0.0-rc2-1", sum), "another library has another number of the build")
    }

    test(s"the licences of what is in that for $system are beside it") {
      val folder = s"META-INF/licenses/prostor-ktx-natives-$system"
      val named = """`([^`/]+\.txt|COPYING[^`]*)`""".r.findAllMatchIn(textOf(resources(s"$folder/LICENCES.md").head)).map(_.group(1).nn).toSet
      val ofOtherSystem = if (system == "linux") Set("gcc.txt", "mingw-w64.txt") else Set("COPYING3", "COPYING.RUNTIME")
      assert(named.size > ofOtherSystem.size)
      for (text <- named -- ofOtherSystem) assert(resources(s"$folder/$text").size == 1, text)
      assert(!textOf(resources(s"$folder/sources.txt").head).contains("etcdec"))
    }
  }

  test("LWJGL has nothing to say of versions that do not fit") {
    val said = ByteArrayOutputStream()
    val builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString, "--enable-native-access=ALL-UNNAMED",
      "-cp", System.getProperty("java.class.path"), "me.kright.prostor.importer.KtxNativesProbe").redirectErrorStream(true)
    val process = builder.start().nn
    process.getInputStream.nn.transferTo(said)
    assert(process.waitFor() == 0 && said.toString == "", said.toString)
  }

  private def resources(path: String): Seq[URL] = classOf[KTX].getClassLoader.nn.getResources(path).nn.asScala.toSeq

  private def textOf(resource: URL): String = String(bytesOf(resource), ISO_8859_1)

  private def bytesOf(resource: URL): Array[Byte] = Using.resource(resource.openStream().nn)(_.readAllBytes().nn)
}
