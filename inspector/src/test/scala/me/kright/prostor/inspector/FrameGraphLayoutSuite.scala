package me.kright.prostor.inspector

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.mutable

class FrameGraphLayoutSuite extends FrameGraphTests {
  private def busy(displays: Int = 3)(using VulkanDevice): FrameGraph = withScope { scope =>
    val made = scope(new GraphBusyFrame)
    FrameGraph.of(recorded(scope(new VulkanFrames))(made.record(_, displays)))
  }

  private def open(graph: FrameGraph): FrameGraphLayout = new FrameGraphLayout(graph, (_, _) => false)

  private def heads(layout: FrameGraphLayout): Seq[String] = layout.cards.filter(_.passes.nonEmpty).map(_.title).toSeq

  private def places(layout: FrameGraphLayout): Seq[(String, Float, Float)] = layout.cards.map(card => (card.name, card.x, card.y)).toSeq

  /** a wire may touch the edge it begins or ends at */
  private def requireClear(layout: FrameGraphLayout): Unit = {
    for (a <- layout.cards; b <- layout.cards if a ne b) {
      assert(a.x + FrameGraphCard.width <= b.x || b.x + FrameGraphCard.width <= a.x || a.y + a.height <= b.y || b.y + b.height <= a.y, s"${a.name} is over ${b.name}")
    }
    for (wire <- layout.wires; (card, port) <- wire.ends) wire.linesTo(card, port) { (fromX, fromY, x, y) =>
      for (other <- layout.cards) {
        val isOver = Math.max(fromX, x) > other.x && Math.min(fromX, x) < other.x + FrameGraphCard.width &&
          Math.max(fromY, y) > other.y && Math.min(fromY, y) < other.y + other.height
        assert(!isOver, s"${wire.from.name} goes over ${other.name} to ${card.name}")
      }
      assert(fromX == x || fromY == y)
      for (band <- layout.bands if fromY == y) assert(y <= band.y || y >= band.y + FrameGraphLayout.bandHeight, "along the name of a group")
    }
    val far = for (wire <- layout.wires if wire.lane >= 0) yield wire
    for (a <- far; b <- far if (a ne b) && a.lane == b.lane) {
      assert(a.last < b.from.column || b.last < a.from.column, s"${a.from.name} and ${b.from.name} are in one lane")
    }
  }

  deviceTest("60 passes stand from left to right in their order, no card is over another and no wire over a card") {
    val graph = busy()
    assert(graph.passes.length == 60)
    val layout = open(graph)
    assert(heads(layout) == graph.passes.map(_.name))
    val ofPasses = layout.cards.filter(_.passes.nonEmpty)
    assert(ofPasses.zip(ofPasses.tail).forall((a, b) => a.x + FrameGraphCard.width < b.x && a.y == b.y))
    for (wire <- layout.wires; (card, _) <- wire.ends) assert(wire.from.x < card.x)
    requireClear(layout)
    assert(places(open(graph)) == places(layout))
  }

  deviceTest("a group is a band while it is open and one card when it is folded, with the sums of its passes and what is read of it") {
    val graph = busy()
    val layout = open(graph)
    assert(layout.bands.map(_.scope.path).take(4) == Seq("frame", "frame/display 0", "frame/display 0/shadows", "frame/display 0/glare/0/0 and so on"))
    assert(layout.bands.count(_.scope.group == "frame/display 1/shadows") == 1)

    val folded = new FrameGraphLayout(graph, (scope, _) => scope.group == "frame/display 1/shadows" || scope.group == "frame/display 2")
    requireClear(folded)
    val shadows = folded.cards.find(_.title == "shadows").get
    assert(shadows.isGroup && shadows.passes.length == 8 && shadows.passes.forall(_.path.startsWith("frame/display 1/shadows/cascade")))
    assert(Math.abs(shadows.share - shadows.passes.map(_.share).sum) < 1e-9 && shadows.lines(2).startsWith("8 passes"))
    val display = folded.cards.find(_.title == "display 2").get
    val left = folded.cards.filter(card => card.column == display.column && card.states.nonEmpty)
    assert(left(0).title == "shown/2/1" && left(0).picture != null, "it is what others read")
    assert(left.drop(1).map(_.title).toSet == Set("shadow/…", "shown/…", "glare/…", "world/depth"))
    assert(folded.wires.exists(wire => (wire.from eq left(0)) && wire.ends.length == 1))

    val whole = new FrameGraphLayout(graph, (_, _) => true)
    assert(heads(whole) == Seq("frame") && whole.wires.isEmpty && whole.width < 25)
  }

  deviceTest("what stays in the frame keeps its order and its name when a display goes") {
    val (three, two) = (open(busy()), open(busy(displays = 2)))
    val names = two.cards.map(_.name).toSet
    assert(three.cards.map(_.name).filter(names).toSeq == two.cards.map(_.name).toSeq)
  }

  deviceTest("textures that no pass draws are one card, an image that is computed is one with a picture for each pass that has written it") {
    withScope { scope =>
      val made = scope(new GraphTestFrame(scope(new ShadercCompiler)))
      val frames = scope(new VulkanFrames)
      made.run(frames)().await()
      val layout = open(FrameGraph.of { VulkanTestObserver.during(FrameGraph.recorder)(made.run(frames)().await()); frames.history.completed.nn })
      requireClear(layout)
      val before = layout.cards.filter(_.column == 0)
      assert(before.map(_.title) == Seq("textures/…", "scene/counts") || before.map(_.title) == Seq("scene/counts", "textures/…"))
      assert(before.find(_.title == "textures/…").get.states.length == 3 && before.forall(_.picture == null))
      val levels = layout.cards.filter(_.title == "glare/levels")
      assert(levels.map(_.name) == Seq("glare/level", "glare/level #2", "glare/level #3").map(pass => s"glare/levels after $pass") && levels.forall(_.picture != null))
      val tone = layout.cards.find(_.title == "tone").get
      assert(tone.ports.map(_.from.name).toSet == levels.map(_.name).toSet + "sky/table after sky/table")
      val move = layout.cards.find(_.title == "move").get
      assert(move.ports.map(port => (port.from.title, port.isMaybe)).toSet == Set(("scene/drawn", true), ("scene/counts", false)))
      val half = layout.cards.find(_.title == "world/half").get
      assert(half.ports.forall(_.isContinued) && half.ports.length == 2)
    }
  }
}
