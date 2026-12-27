package me.kright.prostor.light.shadow

/** What of a tile is to be drawn, in texels from its corner. */
private[light] final class TileRectangle {
  var left, top, right, bottom = 0

  def width: Int = right - left

  def height: Int = bottom - top

  def isEmpty: Boolean = right <= left || bottom <= top

  def texels: Long = if (isEmpty) 0 else width.toLong * height

  def clear(): Unit = {
    left = 0
    top = 0
    right = 0
    bottom = 0
  }

  /** the least one that holds both */
  def add(left: Int, top: Int, right: Int, bottom: Int): Unit = if (right > left && bottom > top) {
    val isFirst = isEmpty
    this.left = if (isFirst) left else Math.min(this.left, left)
    this.top = if (isFirst) top else Math.min(this.top, top)
    this.right = if (isFirst) right else Math.max(this.right, right)
    this.bottom = if (isFirst) bottom else Math.max(this.bottom, bottom)
  }
}
