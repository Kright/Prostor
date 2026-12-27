package me.kright.prostor.raytracing

import java.util.Arrays

/** Versions of meshes that wait for a structure. After [[sort]] those of the fewest triangles are first. */
private[raytracing] final class RayQueue {
  /** triangles and, below them, the version */
  private var all = new Array[Long](64)
  private var itsCount = 0
  private var isSorted = true

  def count: Int = itsCount

  def triangles(i: Int): Int = (all(i) >>> 32).toInt

  def version(i: Int): Int = all(i).toInt

  def add(version: Int, triangles: Int): Unit = {
    if (itsCount == all.length) all = Arrays.copyOf(all, itsCount * 2)
    all(itsCount) = triangles.toLong << 32 | version
    itsCount += 1
    isSorted = false
  }

  def sort(): Unit = {
    if (!isSorted) Arrays.sort(all, 0, itsCount)
    isSorted = true
  }

  def removeFirst(count: Int): Unit = {
    System.arraycopy(all, count, all, 0, itsCount - count)
    itsCount -= count
  }

  def clear(): Unit = itsCount = 0
}
