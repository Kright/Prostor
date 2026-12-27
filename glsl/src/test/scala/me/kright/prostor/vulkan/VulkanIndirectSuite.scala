package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.{read, withScope}
import org.lwjgl.vulkan.VK10.VK_MAKE_API_VERSION

import scala.collection.immutable.ArraySeq

/** Draws whose commands and number the GPU has written. */
class VulkanIndirectSuite extends VulkanGlslSuite {
  private def outOfPlace(use: => Any): String = intercept[IllegalStateException](use).getMessage.nn

  private def isSame(a: VulkanTestPixels, b: VulkanTestPixels): Boolean = a.all.forall((x, y) => a.isSame(b, x, y))

  cardTest("fewer draws than in the list before, in the frame before and in one list: what is left of them is not drawn, in every way") { card =>
    VulkanIndirectWays.each(card) {
      withScope { scope =>
        val quads = scope(new IndirectQuads(glsl))
        val pictures = for (step <- Seq(1, 3, 50)) yield {
          device.queue.run("test/frame")(quads.frame(_, step))
          val seen = VulkanTestPixels.of(quads.picture)
          assert(isSame(seen, quads.direct(0 until quads.total by step)), s"every ${step}th")
          seen
        }
        assert(!isSame(pictures(0), pictures(1)) && !isSame(pictures(1), pictures(2)))

        device.queue.run("test/two frames") { list =>
          quads.frame(list, step = 1)
          quads.frame(list, step = 50)
        }
        assert(isSame(VulkanTestPixels.of(quads.picture), pictures(2)))
      }
    }
  }

  cardTest("cleared and nothing written: nothing is drawn, in every way") { card =>
    VulkanIndirectWays.each(card) {
      withScope { scope =>
        val quads = scope(new IndirectQuads(glsl))
        device.queue.run("test/full")(quads.frame(_, step = 1))
        device.queue.run("test/empty") { list =>
          list.clearDraws(quads.draws.all, quads.count.all)
          quads.render(list)(_.drawIndirect(quads.draws.all, quads.count.all))
        }
        assert(isSame(VulkanTestPixels.of(quads.picture), quads.direct(Seq.empty)))
      }
    }
  }

  cardTest("the commands are emptied only where the device does not read the count") { card =>
    val left = VulkanIndirectWays.each(card) {
      withScope { scope =>
        val draws = scope(new VulkanBuffer[DrawIndexed]("test/draws", 4))
        val counts = scope(new VulkanBuffer[Int]("test/counts", 3))
        device.uploads.write(draws.all)(i => DrawIndexed(i, i, i, i, i))
        device.uploads.write(counts.all)(i => i + 1)
        device.queue.run("test/clear")(_.clearDraws(draws.slice(1, 2), counts.slice(1, 1)))
        assert(read(counts.all) == Seq(1, 0, 3))
        read(draws.all)
      }
    }
    val all = Seq.tabulate(20)(_ / 5)
    val cleared = all.map(i => if (i == 3) 3 else 0)
    assert(left == Seq(if (card.features.contains(VulkanFeature.DrawIndirectCount)) all else cleared, cleared, cleared))
  }

  deviceTest("a part of the commands with a count in the middle of others; a count greater than the part") {
    assume(device.has(VulkanFeature.DrawIndirectCount), "the count is not read")
    withScope { scope =>
      val quads = scope(new IndirectQuads(glsl))
      val counts = scope(new VulkanBuffer[Int]("test/counts", 3))
      device.uploads.write(quads.draws.all)(i => DrawIndexed(6, 1, 0, 0, i))
      device.uploads.write(counts.all)(ArraySeq(0, 7, 1000)(_))
      for ((place, last) <- Seq((1, 27), (2, 30))) {
        device.queue.run("test/part")(quads.render(_)(_.drawIndirect(quads.draws.slice(20, 10), counts.slice(place, 1))))
        assert(isSame(VulkanTestPixels.of(quads.picture), quads.direct(20 until last)), s"until $last")
      }
    }
  }

  cardTest("without a count all of the slice is drawn, after a counted draw too, but for commands of no instances") { card =>
    VulkanIndirectWays.each(card) {
      withScope { scope =>
        val quads = scope(new IndirectQuads(glsl))
        device.uploads.write(quads.draws.all)(i => DrawIndexed(6, if (i == 25 || (3 until 10).contains(i)) 0 else 1, 0, 0, i))
        device.uploads.write(quads.count.all)(_ => 3)
        device.queue.run("test/no count")(quads.render(_) { render =>
          render.drawIndirect(quads.draws.slice(0, 10), quads.count.all)
          render.drawIndirect(quads.draws.slice(20, 10))
        })
        assert(isSame(VulkanTestPixels.of(quads.picture), quads.direct((0 until 3) ++ (20 until 30).filter(_ != 25))))
      }
    }
  }

  deviceTest("more commands than one call takes are drawn by several") {
    withScope { scope =>
      val quads = scope(new IndirectQuads(glsl))
      device.uploads.write(quads.draws.all)(i => DrawIndexed(6, 1, 0, 0, i))
      device.uploads.write(quads.count.all)(_ => 0)
      for (readsCounts <- Seq(true, false)) {
        val inPieces = new VulkanIndirectDraws(readsCounts, atOnce = 3)
        assert(!inPieces.isCounted(quads.draws))
        device.queue.run("test/pieces")(quads.render(_)(render => inPieces.record(render.vk, quads.draws, first = 5, most = 10, quads.count, countAt = 0)))
        assert(isSame(VulkanTestPixels.of(quads.picture), quads.direct(5 until 15)))
      }
      assert(new VulkanIndirectDraws(readsCounts = true, atOnce = quads.total).isCounted(quads.draws))
    }
  }

  deviceTest("the layer is silent about commands and counts cleared, written, drawn, copied and written again") {
    assume(device.instance.layerVersion >= VK_MAKE_API_VERSION(0, 1, 4, 370), "an older layer misses hazards")
    withScope { scope =>
      val quads = scope(new IndirectQuads(glsl))
      val other = scope(new VulkanBuffer[Int]("test/other", 1))
      val noInstances = DrawIndexed(indexCount = 0, instanceCount = 0, firstIndex = 0, vertexOffset = 0, firstInstance = 0)
      device.uploads.write(quads.draws.all)(_ => noInstances)
      val writesDraws = scope(VulkanProbe.writes(quads.draws))
      val writesCount = scope(VulkanProbe.writes(quads.count))
      val readsCount = scope(VulkanProbe.reads(quads.count))
      for (_ <- 0 until 2) device.queue.run("test/list") { list =>
        for (_ <- 0 until 2) {
          list.clearDraws(quads.draws.all, quads.count.all)
          list.clearDraws(quads.draws.all, quads.count.all)
          list.writes(quads.draws).writes(quads.count).compute("write") { _ =>
            writesDraws.run(list)
            writesCount.run(list)
          }
          list.reads(quads.draws).reads(quads.count)
          quads.render(list)(_.drawIndirect(quads.draws.all, quads.count.all))
        }
        list.copy(quads.count.all, other.all)
        list.clearDraws(quads.draws.all, quads.count.all)
        list.compute("read what is cleared")(_ => readsCount.run(list))
        quads.render(list)(_.drawIndirect(quads.draws.all, quads.count.all))
      }
    }
  }

  deviceTest("commands or a count written and not declared, closed, several counts, no indices; a clear inside a bracket") {
    withScope { scope =>
      val quads = scope(new IndirectQuads(glsl))
      import quads.{count, draws}
      val closed = new VulkanBuffer[Int]("test/closed", 1)
      closed.close()
      val closedDraws = new VulkanBuffer[DrawIndexed]("test/closed draws", 1)
      closedDraws.close()
      val several = scope(new VulkanBuffer[Int]("test/several", 3))
      def undeclared(what: String): String = s"$what, which a bracket of this list has written, and the bracket \"quads\" does not declare that it reads it: " +
        "list.reads(buffer) goes before it"

      val list = device.queue.begin("test/list")
      quads.choose(list, step = 1)
      quads.render(list) { render =>
        assert(outOfPlace(render.drawIndirect(draws.all, count.all)) == s"the list \"test/list\": a list of draws is ${undeclared("quads/draws")}")
      }
      list.reads(draws)
      quads.render(list) { render =>
        assert(outOfPlace(render.drawIndirect(draws.all, count.all)) == s"the list \"test/list\": a count of draws is ${undeclared("quads/count")}")
        assert(outOfPlace(render.drawIndirect(draws.all, closed.all)) == "the list \"test/list\" uses test/closed, which is closed")
        assert(outOfPlace(render.drawIndirect(closedDraws.all, several.slice(0, 1))) == "the list \"test/list\" uses test/closed draws, which is closed")
        assert(intercept[IllegalArgumentException](render.drawIndirect(draws.all, several.all)).getMessage ==
          "one count for quads/draws, and 3 of test/several are given")
        assert(outOfPlace(list.clearDraws(draws.all, count.all)) ==
          "the list \"test/list\": inside the bracket \"quads\" only its own commands are recorded, all else goes before it or after it")
      }
      assert(outOfPlace(list.clearDraws(closedDraws.all, count.all)) == "the list \"test/list\" uses test/closed draws, which is closed")
      assert(outOfPlace(list.clearDraws(draws.all, closed.all)) == "the list \"test/list\" uses test/closed, which is closed")
      list.render(quads.pass) { render =>
        assert(outOfPlace(render.drawIndirect(draws.all, count.all)) == "the list \"test/list\": no program is bound")
        quads.bind(render)
        assert(outOfPlace(render.drawIndirect(draws.all, count.all)) == "the list \"test/list\": an indexed draw before `indices`")
      }
      list.close()
    }
  }

  deviceTest("the record has the draws, the dispatches and the barriers of each row") {
    withScope { scope =>
      val quads = scope(new IndirectQuads(glsl))
      val pixels = scope(new VulkanReadback("test/pixels", quads.picture.bytes))
      for (_ <- 0 until 2) device.queue.run("test/warm")(quads.frame(_, step = 1))
      val list = device.queue.begin("test/list")
      quads.frame(list, step = 1)
      list.read(quads.picture, pixels)
      quads.render(list) { render =>
        render.drawIndexed(6)
        render.draw(3)
      }
      list.scope("around")(quads.choose(list, step = 1))
      val record = list.record
      list.close()
      assert(Seq.tabulate(record.rowCount)(i => (record.labelOf(i), record.drawsOf(i), record.dispatchesOf(i), record.barriersOf(i))) == Seq(
        ("quads/draws", 0, 0, 1),
        ("choose", 0, 1, 1),
        ("quads", 1, 0, 2),
        ("test/pixels", 0, 0, 1),
        ("quads", 2, 0, 2),
        ("around", 0, 0, 0),
        ("choose", 0, 1, 2)), "one barrier for all buffers, one for the picture each time it changes its layout")
    }
  }

  cardTest("a device without the first instance of an indirect draw refuses it by name, direct draws remain") { card =>
    val lacking = new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.DrawIndirectFirstInstance)), card)
    try withScope { scope =>
      given VulkanDevice = lacking
      val quads = scope(new IndirectQuads(glsl))
      assert(intercept[VulkanException](device.queue.run("test/list")(quads.frame(_, step = 1))).getMessage ==
        s"the list \"test/list\": $card has no `drawIndirectFirstInstance`, which `drawIndirect` needs: put it into VulkanNeeds.features, or draw directly")
      assert(quads.direct(Seq(0)).rgba(2, 61) == Seq(21, 0, 0, 255))
    } finally lacking.close()
  }
}
