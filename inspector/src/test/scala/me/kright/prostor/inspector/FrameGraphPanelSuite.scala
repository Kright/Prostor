package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

class FrameGraphPanelSuite extends VulkanDeviceSuite {
  private val (red, green, black) = (Seq(255, 0, 0), Seq(0, 255, 0), Seq(0, 0, 0))

  deviceTest("each small picture is the image right after its pass, not at the end of the frame") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      val first = shown.small("world/color after scene/world")
      assert(first.at(0.2, 0.5) == red && first.at(0.8, 0.5) == red)
      val second = shown.small("world/color after world/half")
      assert(second.at(0.2, 0.5) == green && second.at(0.8, 0.5) == red)
      assert(shown.small("world/resolved after world/half").at(0.2, 0.5) == green)
      val depth = shown.small("world/depth after scene/world")
      assert(depth.at(0.5, 0.5).distinct.length == 1 && depth.at(0.5, 0.5).head > 30, "grey by the distance")

      shown.frame()
      val card = shown.card("world/color after world/half")
      val (canvas, middle) = (shown.panel.canvas, card.y + card.height - 0.7f - card.pictureHeight / 2)
      def seen(x: Float): Seq[Int] = shown.picture.rgba(canvas.toX(card.x + x).toInt, canvas.toY(middle).toInt).take(3).toSeq
      assert(seen(FrameGraphCard.width / 2 - 3) == green && seen(FrameGraphCard.width / 2 + 3) == red, "on the card")
    }
  }

  deviceTest("a click on an image opens it large, as it is after that pass, with who has written and who reads it") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      shown.click(shown.card("world/color after scene/world"))
      val text = shown.frame()
      assert(text.contains("written by scene/world") && text.contains("read by world/half") && text.contains("64x64 Rgba8, 4 samples"), text)
      assert(shown.large.at(0.2, 0.5) == red)
      shown.click(shown.card("world/color after world/half"))
      shown.frame()
      assert(shown.large.at(0.2, 0.5) == green && shown.large.at(0.8, 0.5) == red)

      shown.click(shown.card("scene/world"))
      val ofPass = shown.frame()
      assert(ofPass.contains("samples textures/0") && ofPass.contains("draws world/color") && shown.panel.pictures.viewed == null, ofPass)
    }
  }

  deviceTest("a click on a pass shows small what it has painted, and a click there opens it large") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      val canvas = shown.panel.canvas
      shown.click(shown.card("scene/world"))
      shown.frame()
      val pass = canvas.chosen.nn
      val painted = shown.cards.filter(card => card.picture != null && card.picture.writer.nn.path == "scene/world").map(_.name)
      val (width, height) = (ImGui.getIO.getDisplaySizeX, ImGui.getIO.getDisplaySizeY)
      // beside the graph: the first place that leads elsewhere is a picture
      var y = 0.15f * height
      while (canvas.chosen == pass && y < height) {
        shown.click(0.72f * width, y)
        shown.frame()
        y += 15
      }
      assert(painted.contains(canvas.chosen.nn) && shown.panel.pictures.viewed != null)
    }
  }

  deviceTest("groups fold and unfold by the panel, by a click on the name and by two on the card, and what is chosen stays where it is") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      val panel = shown.panel
      def isFolded(title: String): Boolean = shown.cards.exists(card => card.isGroup && card.title == title)

      assert(!isFolded("scene") && !isFolded("glare"))
      val tone = shown.card("tone")
      shown.click(tone)
      val band = panel.layout.nn.bands.find(_.scope.label == "scene").get
      val x = panel.canvas.toX(shown.card("scene/scene/seen").x)
      shown.click(panel.canvas.toX(band.x + 3), panel.canvas.toY(band.y + 0.5f))
      assert(isFolded("scene") && Math.abs(panel.canvas.toX(shown.card("scene folded").x) - x) < 0.5)
      shown.clickTwice(shown.card("scene folded"))
      assert(!isFolded("scene") && Math.abs(panel.canvas.toX(shown.card("scene/scene/seen").x) - x) < 0.5)

      panel.canvas.goTo(shown.card("tone"))
      shown.frame()
      val ofTone = panel.canvas.toX(shown.card("tone").x)
      panel.foldAll()
      shown.frame()
      assert(isFolded("scene") && isFolded("glare") && Math.abs(panel.canvas.toX(shown.card("tone").x) - ofTone) < 0.5)
      panel.unfoldAll()
      shown.frame()
      assert(!isFolded("scene") && !isFolded("glare"))
    }
  }

  deviceTest("many alike passes are folded at first, those of an outermost scope are not") {
    withScope { scope =>
      val busy = scope(new GraphBusyFrame)
      val shown = scope(new GraphTestPanel)
      val frames = shown.frames
      while (shown.panel.layout == null || shown.cards.isEmpty) {
        frames.await()
        shown.screen.frame()
        frames.frame { list =>
          busy.record(list, displays = 1)
          shown.screen.screen.record(list)
        }.await()
      }
      assert(shown.panel.layout.nn.bands.map(_.scope.path) == Seq("frame"))
      assert(shown.cards.filter(_.isGroup).map(_.title) == Seq("display 0"))
    }
  }

  deviceTest("a frozen frame stays: its passes, its pictures, and an image that is opened later, until frames go on") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      val panel = shown.panel
      shown.click(shown.card("world/color after world/half"))
      panel.freeze()
      val kept = shown.keptNumber()
      shown.made.halfBlue = 1f
      for (_ <- 0 until 15) shown.frame()
      assert(panel.isFrozen && panel.graph.number == kept)
      assert(shown.small("world/color after world/half").at(0.2, 0.5) == green && shown.large.at(0.2, 0.5) == green)

      panel.resume()
      for (_ <- 0 until 15) shown.frame()
      assert(panel.graph.number > kept && shown.small("world/color after world/half").at(0.2, 0.5) == Seq(0, 255, 255))
      assert(shown.large.at(0.2, 0.5) == Seq(0, 255, 255))
    }
  }

  deviceTest("images made anew each few frames, and closed ones, do no harm to a graph that shows them, frozen or not") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      shown.click(shown.card("world/color after world/half"))
      for (i <- 0 until 24) {
        if (i % 3 == 0) shown.made.resize(32 + 8 * i)
        if (i == 12) shown.panel.freeze()
        if (i == 20) shown.panel.resume()
        shown.frame()
      }
      shown.frameUntil("the new size")(shown.frame().contains("200x200 Rgba8"))
      assert(shown.small("world/color after world/half").at(0.2, 0.5) == green)
    }
  }

  deviceTest("it does not show itself, and takes a few pictures a frame") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      val record = shown.frames.history.completed.nn.record
      val own = (0 until record.rowCount).map(record.labelOf).count(FrameGraph.isOwn)
      assert(own > 0 && own <= 12)
      assert(!shown.panel.graph.text.contains("inspector/"))
      assert(shown.cards.filter(_.passes.nonEmpty).map(_.title).takeRight(2) == Seq("cleared", "panels"))
    }
  }

  deviceTest("a second after it is closed nothing is recorded and nothing is kept, and it opens again") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      assert(device.queue.observer != null && shown.ownLeft.nonEmpty)
      Thread.sleep(1100)
      shown.frame(isDrawn = false)
      device.queue.flush().await()
      shown.frame(isDrawn = false)
      assert(device.queue.observer == null && shown.live("inspector/pictures").isEmpty)
      val record = shown.frames.history.completed.nn.record
      assert(record.uses.length == 0 && !(0 until record.rowCount).exists(row => FrameGraph.isOwn(record.labelOf(row))))
      shown.settle()
      assert(shown.small("world/color after world/half").at(0.2, 0.5) == green)
    }
  }

  deviceTest("a frame that stands for more than a second between the panel and its drawing is drawn all the same") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      shown.frames.await()
      shown.screen.frame()
      Thread.sleep(1100)
      shown.made.run(shown.frames)(after = shown.screen.screen.record(_)).await()
      assert(device.queue.observer != null && shown.live("inspector/pictures").nonEmpty)
    }
  }

  deviceTest("the large picture is given back with the small ones, though its pass was not met after the last look") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      shown.click(shown.card("world/color after scene/world"))
      assert(shown.ownLeft.contains("inspector/image") && shown.ownLeft.contains("inspector/resolved"))
      shown.screen.frame()
      shown.frames.frame(_ => ()).await()
      Thread.sleep(1100)
      shown.frame(isDrawn = false)
      assert(device.queue.observer == null && !shown.ownLeft.exists(label => label == "inspector/image" || label == "inspector/resolved"), shown.ownLeft)
    }
  }

  deviceTest("a frame is kept until the panel is closed, and may be asked for before it is opened") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel)
      shown.panel.freeze()
      shown.frame(isDrawn = false)
      shown.frame(isDrawn = false)
      val kept = shown.keptNumber()
      for (_ <- 0 until 5) shown.frame()
      assert(shown.panel.isFrozen && shown.panel.graph.number == kept)
      assert(shown.small("world/color after world/half").at(0.2, 0.5) == green)
      Thread.sleep(1100)
      shown.frame(isDrawn = false)
      shown.settle()
      assert(!shown.panel.isFrozen && shown.small("world/color after world/half").at(0.2, 0.5) == green)
    }
  }

  deviceTest("the sums are those of the frame, and a click on the strip goes to the pass") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel).settle()
      val graph = shown.panel.graph
      shown.frameUntil("sums twice a second") {
        val images = graph.resources.filter(_.image != null)
        shown.frame().contains(s"${graph.passes.length} passes  images ${images.size} of ${sizeText(images.map(_.bytes).sum)}")
      }
      assert(shown.frame().contains("the largest: test/screen"))
      // two of five textures, and the checker of the table when its upload is long ago
      assert("no pass is known to use [23] images of ".r.findFirstIn(shown.frame()).nonEmpty)
      shown.click(2390, 88)
      assert(shown.panel.canvas.chosen == "panels", "the last at the right end")
    }
  }

  deviceTest("it opens with the whole frame in sight, in a narrow window too, and a card too small to be read is told beside the mouse") {
    withScope { scope =>
      val shown = scope(new GraphTestPanel(width = 700)).settle()
      val canvas = shown.panel.canvas
      assert(shown.cards.forall(card => canvas.toX(card.x) >= 0 && canvas.toX(card.x + FrameGraphCard.width) <= 700))
      val tone = shown.card("tone")
      assert(!shown.frame().contains(tone.lines.last))
      shown.screen.screen.panels.io.addMousePosEvent(canvas.toX(tone.x + 1), canvas.toY(tone.y + 0.7f))
      shown.frame()
      assert(shown.frame().contains(tone.lines.last))
    }
  }
}
