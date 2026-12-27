package me.kright.prostor.light

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.light.shadow.{ShadowAtlas, ShadowTile}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** What the GPU takes to draw and to copy tiles, without validation. The argument is a part of the name of a device. */
object ShadowAtlasBenchmark {
  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("atlas", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device, medians in us")
      val atlas = ofDevice(new ShadowAtlas("bench/atlas", pageLimit = 2))
      val flat = ofDevice(new FlatDepth(glsl))
      for (side <- ArraySeq(64, 256, 1024)) measureTiles(atlas, flat, side, count = Math.min(128, 2048 * 2048 / side / side / 2))
      measureCopies(atlas, side = 128, count = 128)
    }
  }

  private def measureTiles(atlas: ShadowAtlas, flat: FlatDepth, side: Int, count: Int)(using VulkanDevice): Unit = {
    val tiles = ArraySeq.fill(count)(atlas.take(side))
    val page = atlas.pageOf(tiles.head)
    println(s"$count tiles of $side, a plane in each")
    GpuTimes.print(ArraySeq(
      ("a pass for each", { list =>
        for (tile <- tiles) list.render(page.cleared, tile.x, tile.y, side, side)(render => flat.draw(render, page.cleared, depth = 0.5f))
      }),
      ("one pass, each emptied before its draw", { list =>
        val pass = page.continued(list)
        list.render(pass) { render =>
          for (tile <- tiles) {
            render.within(tile.x, tile.y, side, side)
            render.clearDepth(0f)
            flat.draw(render, pass, depth = 0.5f)
          }
        }
      }),
      ("one pass, all emptied before the first draw", { list =>
        val pass = page.continued(list)
        list.render(pass) { render =>
          for (tile <- tiles) {
            render.within(tile.x, tile.y, side, side)
            render.clearDepth(0f)
          }
          for (tile <- tiles) {
            render.within(tile.x, tile.y, side, side)
            flat.draw(render, pass, depth = 0.5f)
          }
        }
      })))
    tiles.foreach(atlas.give)
  }

  private def measureCopies(atlas: ShadowAtlas, side: Int, count: Int)(using device: VulkanDevice): Unit = {
    val from = ArraySeq.fill(256)(atlas.take(side))
    val to = ArraySeq.fill(256)(atlas.take(side))
    val (first, second) = (atlas.pageOf(from.head), atlas.pageOf(to.head))
    device.queue.run("fill")(list => for (page <- ArraySeq(first, second)) list.render(page.cleared)(_ => ()))

    def rectangles(targets: ArraySeq[ShadowTile], numbers: Range): VulkanCopyRectangles = {
      val all = new VulkanCopyRectangles
      for (i <- numbers) all.add(from(i).x, from(i).y, targets(i).x, targets(i).y, side, side)
      all
    }

    val (across, within) = (rectangles(to, 0 until count), rectangles(from.drop(count), 0 until count))
    val apart = ArraySeq.tabulate(count)(i => rectangles(to, i to i))
    println(s"$count copies of $side")
    GpuTimes.print(ArraySeq(
      ("one call, into another page", _.copy(first.image.whole, second.image.whole, across)),
      ("one call, within a page", _.copy(first.image.whole, first.image.whole, within)),
      ("a call for each", list => apart.foreach(list.copy(first.image.whole, second.image.whole, _)))))
    (from ++ to).foreach(atlas.give)
  }
}
