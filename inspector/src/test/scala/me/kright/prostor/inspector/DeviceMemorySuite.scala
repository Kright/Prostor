package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

class DeviceMemorySuite extends VulkanDeviceSuite {
  private inline val allNs = 1_000_000_000L

  private def image(label: String, size: Int = 64)(using VulkanDevice): VulkanImage =
    new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgba8, size, size))

  private def at(root: MemoryNode, path: String): MemoryNode =
    path.split("/").nn.foldLeft(root)((node, name) => node.children.find(_.name == name).getOrElse(fail(s"no $name of $path")))

  deviceTest("a name has the memory of all inside it, the largest comes first, and what has none is not there") {
    withScope { scope =>
      val walls = scope(image("models/house/walls", 256))
      val roof = scope(image("models/house/roof"))
      val lods = Seq.tabulate(3)(i => scope(new VulkanBuffer[Int]("models/house/roof/lods", 100 * (i + 1))))
      val house = scope(new VulkanBuffer[Int]("models/house", 500))
      scope(new VulkanTestFence("models/house/fence"))

      val tree = new MemoryTree(device.lifetimes)
      assert(tree.grow("", allNs))
      val shown = at(tree.root, "models/house")
      val inside = (Seq[VulkanResource](walls, roof, house) ++ lods).map(_.allocatedBytes)
      assert(shown.bytes == inside.sum && shown.count == 6 && shown.path == "models/house" && shown.shape == house.shape)
      assert(shown.children.map(_.name) == Seq("walls", "roof"))
      assert(at(shown, "walls").bytes == walls.allocatedBytes && at(shown, "walls").shape == walls.shape && at(shown, "walls").children.isEmpty)
      assert(at(shown, "roof").shape == roof.shape)
      val three = at(shown, "roof/lods")
      assert(three.count == 3 && three.bytes == lods.map(_.allocatedBytes).sum && three.shape == "3 of one label")

      val alive = device.lifetimes.live
      val images = alive.collect { case image: VulkanImage => image.allocatedBytes }
      assert(tree.total.images == images.count(_ > 0) && tree.total.imageBytes == images.sum)
      assert(tree.total.imageBytes + tree.total.bufferBytes == alive.map(_.allocatedBytes).sum && tree.root.bytes == alive.map(_.allocatedBytes).sum)
    }
  }

  deviceTest("the tree is counted anew when something is made or closed, not sooner than in half a second, and stays otherwise") {
    withScope { scope =>
      val first = scope(image("test/first"))
      val tree = new MemoryTree(device.lifetimes)
      assert(tree.grow("", allNs) && !tree.grow("", allNs))
      Thread.sleep(510)
      assert(!tree.grow("", allNs))
      val second = scope(image("test/second"))
      assert(tree.grow("", allNs) && at(tree.root, "test").children.size == 2)
      first.close()
      assert(!tree.grow("", allNs))
      Thread.sleep(510)
      assert(tree.grow("", allNs) && at(tree.root, "test").children.map(_.name) == Seq("second"))
    }
  }

  deviceTest("only labels with the part that is looked for are in the tree, at once when it changes, and the sums stay of all") {
    withScope { scope =>
      for (label <- Seq("models/house/walls", "models/barn/walls", "models/barn/roof")) scope(image(label))
      val tree = new MemoryTree(device.lifetimes)
      tree.grow("", allNs)
      val all = tree.total.imageBytes
      assert(tree.grow("n/wa", allNs) && tree.root.count == 1 && at(tree.root, "models/barn/walls").count == 1)
      assert(tree.total.imageBytes == all)
      assert(tree.grow("nobody", allNs) && tree.root.children.isEmpty)
      assert(tree.grow("", allNs) && at(tree.root, "models").count == 3)
    }
  }

  deviceTest("a frame counts a part, and the last tree stays until the next is whole") {
    withScope { scope =>
      for (i <- 0 until 100) scope(new VulkanBuffer[Int](s"test/$i", 1))
      val tree = new MemoryTree(device.lifetimes)
      var steps = 1
      while (!tree.grow("", budgetNs = 0) && steps < 1000) {
        assert(tree.root.children.isEmpty)
        steps += 1
      }
      assert(steps >= 100 / 16 && at(tree.root, "test").count == 100)
    }
  }

  for (scale <- Seq(1.0, 1.5)) deviceTest(s"the panel shows the heaps, the sums and what is open of the tree, at scale $scale") {
    withScope { scope =>
      for (house <- 0 until 60; part <- Seq("walls" -> 256, "roof" -> 128)) scope(image(s"models/house$house/${part._1}", part._2 + house))
      scope(new VulkanBuffer[Int]("terrain/heights", 1 << 20))
      val memory = new DeviceMemory
      val panel = scope(new PanelTestScreen((560 * scale).toInt, (420 * scale).toInt, scale)(memory.draw()))

      memory.open("models")
      memory.open("models/house59")
      val shown = panel.frameWith("models")
      for (text <- Seq("device: ", " ours ", "images: ", "buffers: ", "models", "house59", "walls", "315x315 Rgba8", "120")) assert(shown.contains(text), s"$text in $shown")
      assert(shown.indexOf("models") < shown.indexOf("house59") && shown.indexOf("walls") < shown.indexOf("roof"))
      panel.draw().save(s"memory-$scale")

      memory.open("models", isOpen = false)
      val closed = panel.frame()
      assert(!closed.contains("house59") && closed.contains("terrain") && closed.contains("4.2 MB") && !closed.contains("heights"), closed)
      memory.open("terrain")
      assert(panel.frame().contains("heights"))
    }
  }

  deviceTest("a click on a name opens and closes it") {
    withScope { scope =>
      scope(image("aa/bb/cc", 1024))
      val memory = new DeviceMemory
      val panel = scope(new PanelTestScreen(500, 300)(memory.draw()))
      val io = panel.screen.panels.io

      panel.frameWith("aa")
      assert(!panel.frame().contains("bb"))
      var row = 30
      while (!panel.frame().contains("bb") && row < 300) {
        row += 5
        io.addMousePosEvent(15f, row.toFloat)
        panel.frame()
        for (isDown <- Seq(true, false)) {
          io.addMouseButtonEvent(0, isDown)
          panel.frame()
        }
      }
      assert(panel.frame().contains("bb") && !panel.frame().contains("cc"))
      Thread.sleep(400)
      for (isDown <- Seq(true, false)) {
        io.addMouseButtonEvent(0, isDown)
        panel.frame()
      }
      assert(!panel.frame().contains("bb"))
    }
  }
}
