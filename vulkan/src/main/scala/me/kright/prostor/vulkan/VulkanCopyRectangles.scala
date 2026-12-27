package me.kright.prostor.vulkan

/** Rectangles of texels for one [[VulkanCommandList.copy]] from image to image, filled again and again without allocation. */
final class VulkanCopyRectangles {
  /** six numbers a rectangle, in the order of [[add]] */
  private var numbers = new Array[Int](16 * VulkanCopyRectangles.fields)
  private var count = 0

  def size: Int = count

  /** the corners are the top left ones, in texels of the views copied */
  def add(fromX: Int, fromY: Int, toX: Int, toY: Int, width: Int, height: Int): Unit = {
    val at = count * VulkanCopyRectangles.fields
    if (at == numbers.length) numbers = java.util.Arrays.copyOf(numbers, at * 2)
    numbers(at) = fromX
    numbers(at + 1) = fromY
    numbers(at + 2) = toX
    numbers(at + 3) = toY
    numbers(at + 4) = width
    numbers(at + 5) = height
    count += 1
  }

  def clear(): Unit = {
    count = 0
  }

  def fromX(index: Int): Int = numbers(index * VulkanCopyRectangles.fields)

  def fromY(index: Int): Int = numbers(index * VulkanCopyRectangles.fields + 1)

  def toX(index: Int): Int = numbers(index * VulkanCopyRectangles.fields + 2)

  def toY(index: Int): Int = numbers(index * VulkanCopyRectangles.fields + 3)

  def width(index: Int): Int = numbers(index * VulkanCopyRectangles.fields + 4)

  def height(index: Int): Int = numbers(index * VulkanCopyRectangles.fields + 5)

  def texels: Long = {
    var sum = 0L
    var i = 0
    while (i < count) {
      sum += width(i).toLong * height(i)
      i += 1
    }
    sum
  }
}


private object VulkanCopyRectangles {
  private inline val fields = 6
}
