package me.kright.prostor.model

import org.scalatest.funsuite.AnyFunSuite

import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.Files
import scala.util.Random

class FileMemorySuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  test("a file is read whole, one that is not there is an IOException") {
    val path = Files.createTempFile("prostor", ".bin")
    for (length <- Seq(0, 1, 100_003)) {
      val bytes = new Random(1).nextBytes(length)
      Files.write(path, bytes)
      val memory = FileMemory.read(path)
      assert(memory.isNative && memory.toArray(JAVA_BYTE).sameElements(bytes))
    }
    Files.delete(path)
    intercept[IOException](FileMemory.read(path))
  }
}
