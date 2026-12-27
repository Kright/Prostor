package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.*

import scala.util.Random

class VulkanCopyRectanglesSuite extends VulkanDeviceSuite {
  private val square = VulkanImageInfo("test/image", VulkanFormat.D16, 32, 32)

  deviceTest("rectangles go into other places of another image by one command, and all around them stays: every format of plain texels") {
    withScope { scope =>
      for (format <- VulkanFormat.values if !format.isCompressed) {
        val random = new Random(format.ordinal)
        val from = filled(scope, square.copy(label = "test/from", format = format, width = 96, height = 40, mipLevels = 2), seed = 1)
        val to = filled(scope, square.copy(label = "test/to", format = format, width = 64, height = 80, layers = 3), seed = 2)
        val (source, target) = (from.view(mips = 1 to 1), to.view(layers = 1 to 1))
        // cells of 8x8 in a random order, no place is written twice
        val rectangles = rectanglesOf(random.shuffle((0 until 80).toList).take(50).map { cell =>
          val (width, height) = (1 + random.nextInt(8), 1 + random.nextInt(8))
          Rectangle(random.nextInt(49 - width), random.nextInt(21 - height), cell % 8 * 8, cell / 8 * 8, width, height)
        })
        val untouched = read(to.view(layers = 0 to 0)) ++ read(to.view(layers = 2 to 2))
        val expected = copied(read(source), source, read(target), target, rectangles)
        val list = device.queue.record("test/copy")(_.copy(source, target, rectangles))
        assert(list.record.rowCount == 1 && list.record.bytesOf(0) == rectangles.texels * format.blockBytes)
        device.queue.submit(list)
        assert(isSame(read(target), expected), format)
        assert(isSame(read(to.view(layers = 0 to 0)) ++ read(to.view(layers = 2 to 2)), untouched), format)
      }
    }
  }

  deviceTest("rectangles go into other places of the same mip, after a copy into it and before another one") {
    withScope { scope =>
      for (format <- Seq(VulkanFormat.D16, VulkanFormat.D32Float, VulkanFormat.Rgba8)) {
        val image = filled(scope, square.copy(format = format), seed = 3)
        val other = filled(scope, square.copy(label = "test/other", format = format), seed = 4)
        val inside = rectanglesOf(Seq(Rectangle(0, 0, 16, 0, 16, 16), Rectangle(3, 4, 1, 17, 4, 12), Rectangle(31, 20, 0, 31, 1, 1)))
        val expected = copied(read(other.whole), other.whole, read(other.whole), other.whole, inside)
        val ends = scope(new VulkanImage(square.copy(label = "test/ends", format = format)))
        device.queue.run("test/copies") { list =>
          list.copy(other.whole, image.whole)
          list.copy(image.whole, image.whole, inside)
          list.copy(image.whole, ends.whole)
        }
        assert(isSame(read(image.whole), expected), format)
        assert(isSame(read(ends.whole), expected), format)
      }
    }
  }

  deviceTest("layers of an image take rectangles from others of it") {
    withScope { scope =>
      val image = filled(scope, square.copy(layers = 4), seed = 5)
      val (from, to) = (image.view(layers = 0 to 1), image.view(layers = 2 to 3))
      val rectangles = rectanglesOf(Seq(Rectangle(4, 4, 4, 4, 9, 3)))
      val expected = for (i <- 0 to 1) yield {
        val (source, target) = (image.view(layers = i to i), image.view(layers = 2 + i to 2 + i))
        copied(read(source), source, read(target), target, rectangles)
      }
      device.queue.run("test/copy")(_.copy(from, to, rectangles))
      assert(isSame(read(to), expected.reduce(_ ++ _)))
    }
  }

  deviceTest("no rectangles are no command; an image nobody has written into is not copied from, within itself neither") {
    withScope { scope =>
      val empty = scope(new VulkanImage(square.copy(label = "test/empty")))
      val image = filled(scope, square, seed = 6)
      val rectangles = new VulkanCopyRectangles
      val list = device.queue.record("test/none")(_.copy(empty.whole, image.whole, rectangles))
      assert(list.record.rowCount == 0)
      device.queue.submit(list)
      rectangles.add(0, 0, 8, 8, 4, 4)
      for (to <- Seq(image, empty)) {
        val refused = device.queue.record("test/copy")(_.copy(empty.whole, to.whole, rectangles))
        assert(intercept[IllegalStateException](device.queue.submit(refused)).getMessage.contains("mip 0 of layer 0 of test/empty is copied"))
        refused.close()
      }
    }
  }

  deviceTest("a rectangle that is not inside its images, or images that do not go together, are refused by name") {
    withScope { scope =>
      val image = filled(scope, square, seed = 7)
      val other = filled(scope, square.copy(label = "test/other", width = 16, layers = 2, mipLevels = 2), seed = 8)
      val floats = filled(scope, square.copy(label = "test/floats", format = VulkanFormat.D32Float), seed = 9)
      val packed = filled(scope, square.copy(label = "test/packed", format = VulkanFormat.Bc7), seed = 10)
      val layer = other.view(mips = 0 to 0, layers = 1 to 1)
      val list = device.queue.begin("test/list")

      def refused(from: VulkanImageView, to: VulkanImageView, rectangle: Rectangle): String =
        intercept[IllegalArgumentException](list.copy(from, to, rectanglesOf(Seq(Rectangle(0, 0, 0, 0, 1, 1), rectangle)))).getMessage

      for (rectangle <- Seq(Rectangle(0, 0, 0, 0, 0, 1), Rectangle(0, 0, 0, 0, 1, -1), Rectangle(-1, 0, 0, 0, 2, 1), Rectangle(0, 0, 0, -1, 1, 2),
        Rectangle(0, 0, 9, 0, 8, 1), Rectangle(0, 31, 0, 0, 1, 2), Rectangle(Int.MaxValue, 0, 0, 0, 1, 1), Rectangle(0, 0, 0, 0, 17, 1))) {
        assert(refused(image.whole, layer, rectangle).contains(s"the rectangle 1, ${rectangle.width}x${rectangle.height} at " +
          s"(${rectangle.fromX}, ${rectangle.fromY}) of test/image into (${rectangle.toX}, ${rectangle.toY}) of $layer"))
      }
      val mips = scope(new VulkanImage(square.copy(label = "test/mips", mipLevels = 2)))
      val readback = scope(new VulkanReadback("test/readback", mips.whole.bytes))
      assert(intercept[IllegalArgumentException](list.read(mips.whole, readback)).getMessage.contains("those of D16 are read one by one"))
      val good = Rectangle(0, 0, 8, 8, 1, 1)
      for ((from, to) <- Seq((image, floats), (image, other), (packed, packed))) {
        assert(refused(from.whole, to.whole, good).contains(s"rectangles of ${from.label} of ${from.shape} are copied into ${to.label} of ${to.shape}"))
      }
      val layers = filled(scope, square.copy(label = "test/layers", layers = 3), seed = 11)
      assert(refused(layers.view(layers = 0 to 1), layers.view(layers = 1 to 2), good).contains("which has some of its layers and not all"))
      list.close()
    }
  }

  deviceTest("a rectangle copied over itself is told by the layer") {
    withScope { scope =>
      val image = filled(scope, square, seed = 11)
      val told = intercept[VulkanValidationException] {
        device.queue.run("test/copy")(_.copy(image.whole, image.whole, rectanglesOf(Seq(Rectangle(0, 0, 2, 2, 8, 8)))))
      }
      assert(told.getMessage.contains("overlap"), told.getMessage)
    }
  }

  private def rectanglesOf(all: Seq[Rectangle]): VulkanCopyRectangles = {
    val rectangles = new VulkanCopyRectangles
    all.foreach(one => rectangles.add(one.fromX, one.fromY, one.toX, one.toY, one.width, one.height))
    rectangles
  }

  private def filled(scope: CloseableScope, info: VulkanImageInfo, seed: Int)(using VulkanDevice): VulkanImage = {
    val image = scope(new VulkanImage(info))
    upload(image.whole, noise(image.whole, seed))
    image
  }

  /** what is to be in `to` by a copy on the CPU */
  private def copied(from: Array[Byte], fromView: VulkanImageView, to: Array[Byte], toView: VulkanImageView, rectangles: VulkanCopyRectangles): Array[Byte] = {
    val bytes = fromView.format.blockBytes
    val result = to.clone()
    for (i <- 0 until rectangles.size; row <- 0 until rectangles.height(i)) {
      System.arraycopy(from, ((rectangles.fromY(i) + row) * fromView.width + rectangles.fromX(i)) * bytes,
        result, ((rectangles.toY(i) + row) * toView.width + rectangles.toX(i)) * bytes, rectangles.width(i) * bytes)
    }
    result
  }
}


private final case class Rectangle(fromX: Int, fromY: Int, toX: Int, toY: Int, width: Int, height: Int)
