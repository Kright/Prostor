package me.kright.prostor.importer

import me.kright.prostor.importer.cache.MemoryInputStream

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.MemorySegment

class MemoryInputStreamSuite extends AnyFunSuite {
  private val bytes = Array.tabulate(300)(_.toByte)

  test("every byte comes, one at a time or by many, and then the end") {
    val stream = MemoryInputStream(MemorySegment.ofArray(bytes))
    for (i <- 0 until 256) assert(stream.read() == i)
    val rest = new Array[Byte](100)
    assert(stream.read(rest, 10, 90) == 44 && rest.slice(10, 54).sameElements(bytes.drop(256)))
    assert(stream.read() == -1 && stream.read(rest, 0, 100) == -1 && stream.read(rest, 0, 0) == 0)
  }
}
