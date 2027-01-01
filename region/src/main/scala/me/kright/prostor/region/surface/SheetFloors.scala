package me.kright.prostor.region.surface

import me.kright.prostor.region.RegionGroundKind

import scala.collection.mutable.ArrayBuffer

/** Which triangles of a [[Sheet]] carry who stands on them, and what each of them is. */
final class SheetFloors {
  val triangles: ArrayBuffer[Int] = ArrayBuffer.empty
  val kinds: ArrayBuffer[RegionGroundKind] = ArrayBuffer.empty

  def add(triangle: Int, kind: RegionGroundKind): Unit = {
    triangles += triangle
    kinds += kind
  }
}
