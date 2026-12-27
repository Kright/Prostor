package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** All levels in one pass over the image from top to bottom: beside the levels themselves only three rows of each are held. */
object MipChain {
  def levelCount(width: Int, height: Int): Int =
    Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(width, height))

  def make(source: MipSource)(using Arena): ArraySeq[Pixels] = {
    val levels = ArraySeq.tabulate(levelCount(source.width, source.height)) { i =>
      Pixels.allocate(Math.max(source.width >> i, 1), Math.max(source.height >> i, 1))
    }
    val first = levels.indices.foldRight(null: MipLevelWriter | Null) { (i, next) => MipLevelWriter(source, i, levels(i), next) }.nn
    val row = new Array[Float](source.width * 4)
    for (y <- FastRange(source.height)) {
      source.read(y, row)
      first.take(y, row)
    }
    levels
  }
}
