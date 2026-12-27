package me.kright.prostor.importer

import me.kright.prostor.importer.cache.FileStamp

import org.scalatest.funsuite.AnyFunSuite

class FileStampSuite extends AnyFunSuite {
  test("a file that was changed in any way less than 2 s before is young") {
    val second = 1_000_000_000L
    for (stamp <- Vector(FileStamp(bytes = 1, modifiedNs = 10 * second, changedNs = 5 * second), FileStamp(bytes = 1, modifiedNs = 5 * second, changedNs = 10 * second))) {
      assert(!stamp.isOlderThan(10_000) && !stamp.isOlderThan(12_000) && stamp.isOlderThan(12_001))
    }
  }
}
