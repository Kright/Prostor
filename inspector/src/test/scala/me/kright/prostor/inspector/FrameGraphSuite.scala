package me.kright.prostor.inspector

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class FrameGraphSuite extends FrameGraphTests {
  private def cleared(image: VulkanImage, label: String): VulkanRenderPass =
    new VulkanRenderPass(label, ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0f, 0f, 0f, 1f))))

  private def target(label: String, size: Int = 64)(using VulkanDevice): VulkanImage =
    new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgba8, size, size, target = true))

  deviceTest("the passes of two lists read what the last pass before them has written, by mips, through attachments, resolves, pushes and copies") {
    withScope { scope =>
      val made = scope(new GraphTestFrame(scope(new ShadercCompiler)))
      val frames = scope(new VulkanFrames)
      made.run(frames)().await()
      VulkanTestObserver.during(FrameGraph.recorder)(made.run(frames)().await())
      frames.await()
      val graph = FrameGraph.of(frames.history.completed.nn)
      assert(told(graph) == Seq(
        "uploads:  -> CopiesInto scene/places after uploads",
        "sky/table: Samples textures/2 -> Writes sky/table after sky/table",
        "scene/scene/seen: CopiesFrom scene/places after uploads -> CopiesInto scene/seen after scene/scene/seen",
        "scene/choose: Reads scene/seen after scene/scene/seen -> Writes scene/drawn after scene/choose",
        "scene/move: Writes scene/drawn after scene/choose, Reads scene/counts -> Writes scene/drawn after scene/move",
        "scene/world: Reads scene/drawn after scene/move, Samples textures/0, Samples textures/1" +
          " -> Draws world/color after scene/world, Draws world/depth after scene/world",
        "world/half: Continues world/color after scene/world, Continues world/depth after scene/world" +
          " -> Continues world/color after world/half, Resolves world/resolved after world/half, Continues world/depth after world/half",
        "own/clear:  -> CopiesInto own/image after own/clear",
        "glare/level: Samples world/resolved after world/half -> Writes glare/levels after glare/level",
        "glare/level #2: Samples glare/levels after glare/level -> Writes glare/levels after glare/level #2",
        "glare/level #3: Samples glare/levels after glare/level #2 -> Writes glare/levels after glare/level #3",
        "tone: Samples sky/table after sky/table, Samples glare/levels after glare/level, Samples glare/levels after glare/level #2," +
          " Samples glare/levels after glare/level #3 -> Draws world/shown after tone",
        "world/copy: CopiesFrom world/shown after tone -> CopiesInto world/copy after world/copy",
        "scene/chosen: CopiesFrom scene/drawn after scene/move -> CopiesInto scene/chosen after scene/chosen"))
      val byLabel = graph.resources.map(resource => resource.label -> resource).toMap
      assert(byLabel("world/color").bytes == made.world.allocatedBytes && byLabel("world/color").isDrawn && !byLabel("textures/0").isDrawn)
      assert(graph.passAt("scene/world").nn.draws == 1 && graph.passAt("scene/world").nn.triangles == 1 && graph.passAt("glare/level").nn.dispatches == 1)
    }
  }

  deviceTest("the same as text: a line a pass, what a shader may only write is marked, the largest first") {
    withScope { scope =>
      val made = scope(new GraphTestFrame(scope(new ShadercCompiler)))
      val frames = scope(new VulkanFrames)
      made.run(frames)().await()
      val silent = FrameGraph.of(frames.history.completed.nn).text
      assert(silent.contains("not recorded") && !silent.contains("textures/0"))
      VulkanTestObserver.during(FrameGraph.recorder)(made.run(frames)().await())
      val text = FrameGraph.of(frames.history.completed.nn).text
      assert(text.contains("scene/move (1 dispatch): scene/drawn?, scene/counts -> scene/drawn"), text)
      assert(text.contains("scene/world (1 draw, 1 triangle): scene/drawn, textures/0, textures/1 -> world/color, world/depth"))
      assert(text.contains("14 passes") && text.contains("world/color: 64x64 Rgba8, 4 samples") && !text.contains("not recorded"))
      assert(text.indexOf("B  world/color") < text.indexOf("B  world/resolved"))
    }
  }

  deviceTest("a pass comes into its place when it is met later, and what is not met for three seconds is forgotten") {
    withScope { scope =>
      val image = scope(target("test/image"))
      val frames = scope(new VulkanFrames)
      val graph = new FrameGraph

      def add(labels: String*): Unit = {
        graph.add(recorded(frames)(list => for (label <- labels) list.render(cleared(image, label))(_ => ())))
        graph.refresh()
      }

      add("a", "c")
      add("a", "b", "c", "a")
      assert(graph.passes.map(_.path) == Seq("a", "b", "c", "a #2") && graph.passes.indices.forall(i => graph.passes(i).index == i))
      add("a", "c")
      assert(graph.passes.map(_.path) == Seq("a", "b", "c", "a #2"))
      Thread.sleep(3100)
      add("a", "c")
      assert(graph.passes.map(_.path) == Seq("a", "c"))
    }
  }

  deviceTest("the times are means of the frames between two calls, without what the inspector does itself") {
    withScope { scope =>
      val image = scope(target("test/image", size = 1024))
      val frames = scope(new VulkanFrames)
      val taken = for (count <- Seq(1, 3)) yield recorded(frames) { list =>
        list.scope("work")(for (_ <- 0 until count) list.render(cleared(image, "clear"))(_ => ()))
        list.render(cleared(image, "inspector/own"))(_ => ())
      }
      val graph = new FrameGraph
      taken.foreach(graph.add)
      graph.refresh()
      assert(graph.passes.map(_.path) == Seq("work/clear", "work/clear #2", "work/clear #3"))

      def sum(frame: VulkanFrame, label: String): Long =
        (0 until frame.record.rowCount).filter(frame.record.labelOf(_) == label).map(frame.record.gpuNsOf).sum

      if (taken(0).gpuNs >= 0) {
        val ofPasses = graph.passes.map(_.gpuNs).sum
        assert(Math.abs(ofPasses - taken.map(sum(_, "clear")).sum / 2) <= 3, "each is rounded")
        assert(Math.abs(graph.gpuNs - taken.map(frame => frame.gpuNs - sum(frame, "inspector/own")).sum / 2) <= 1)
        assert(graph.passes.map(_.share).sum <= 1.0001)
      }
    }
  }

  deviceTest("two images of one label are two, and one made anew is the same") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      val graph = new FrameGraph
      for (_ <- 0 until 2) withScope { ofFrame =>
        val (first, second) = (ofFrame(target("test/image")), ofFrame(target("test/image", size = 32)))
        graph.add(recorded(frames) { list =>
          list.render(cleared(first, "first"))(_ => ())
          list.render(cleared(second, "second"))(_ => ())
        })
      }
      assert(graph.resources.map(_.label).toSeq == Seq("test/image", "test/image #2"))
      assert(graph.resources.map(_.resource.isClosed).toSeq == Seq(true, true))
      assert(told(graph.passAt("second").nn.writes) == "Draws test/image #2 after second")
    }
  }
}
