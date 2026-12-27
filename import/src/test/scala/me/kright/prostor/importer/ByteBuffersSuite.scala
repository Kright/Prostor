package me.kright.prostor.importer

import me.kright.prostor.importer.cache.{Checksum, ModelSources}

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.{CREATE_NEW, DELETE_ON_CLOSE, READ, SPARSE, WRITE}
import java.nio.file.Files
import java.nio.ByteBuffer
import scala.collection.immutable.ArraySeq
import scala.util.Using

class ByteBuffersSuite extends AnyFunSuite {
  test("memory over 2 GB comes whole and in order, and has a digest and a checksum") {
    val folder = Files.createTempDirectory("prostor-large")
    val size = (2L << 30) + 5
    Using.resources(FileChannel.open(folder.resolve("sparse"), CREATE_NEW, SPARSE, READ, WRITE, DELETE_ON_CLOSE), Arena.ofShared()) { (channel, arena) =>
      channel.write(ByteBuffer.wrap(Array[Byte](7)), size - 1)
      val memory = channel.map(FileChannel.MapMode.READ_ONLY, 0, size, arena)
      assert(ByteBuffers.of(memory).map(_.remaining.toLong).toVector == Vector(1L << 30, 1L << 30, 5L))
      assert(ByteBuffers.of(memory).toVector.last.get(4) == 7)
      assert(Checksum.of(ArraySeq(memory)) == Checksum.of(ArraySeq(memory.asSlice(0, 1000), memory.asSlice(1000, 1 << 30), memory.asSlice(1000 + (1L << 30)))))
      assert(ModelSources.sha256(memory).length == 64)
    }
    Files.delete(folder)
  }

  test("no memory gives no buffer") {
    assert(ByteBuffers.of(MemorySegment.NULL).isEmpty)
  }
}
