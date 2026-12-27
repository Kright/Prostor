package me.kright.prostor.monitors

import me.kright.prostor.glfw.GlfwMonitor
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class MonitorDeskSuite extends AnyFunSuite {
  private def monitor(name: String, x: Int, y: Int = 0, width: Int = 2560, height: Int = 1440, widthM: Double = 0.597, heightM: Double = 0.336): GlfwMonitor =
    GlfwMonitor(handle = name.hashCode, name, x, y, width, height, refreshHz = 60, widthM, heightM, scale = 1)

  private val three = ArraySeq(monitor("DP-0", 0), monitor("DP-2", 2560), monitor("DP-4", 5120))

  private def refusal(monitors: GlfwMonitor*): String =
    new MonitorDesk(ArraySeq.from(monitors), monitors.headOption.getOrElse(null)).refusal.nn

  test("three alike side by side are a row, wherever on the desktop it begins and whichever of them the window is on") {
    for (own <- three) {
      val desk = new MonitorDesk(three, own)
      assert(desk.row == three && desk.refusal == null && !desk.isJoined)
    }
    val lower = three.map(monitor => monitor.copy(x = monitor.x - 3000, y = 200))
    assert(new MonitorDesk(lower, lower(0)).row == lower)
    val upright = ArraySeq.tabulate(3)(i => monitor(s"DP-$i", 1080 * i, width = 1080, height = 1920, widthM = 0.3, heightM = 0.53))
    assert(new MonitorDesk(upright, upright(1)).refusal == null)
  }

  test("a fourth monitor elsewhere is left alone, and one that shows the same as another is no fourth") {
    for (other <- ArraySeq(monitor("HDMI-0", 7680, width = 1920, height = 1080), monitor("HDMI-0", 2560, y = -1440), monitor("HDMI-0", 8000), three(1).copy(handle = 7, name = "HDMI-0"))) {
      val all = (three :+ other).sortBy(_.x)
      assert(new MonitorDesk(all, three(1)).row.map(_.x) == three.map(_.x), other)
    }
  }

  test("other desks have no row, and a player is told why") {
    assert(refusal() == "three monitors in a row are needed, and there is none")
    assert(refusal(three(0)).endsWith("there is one"))
    assert(refusal(three(0), three(1)).endsWith("there are two"))
    assert(refusal(three(0), three(1), monitor("DP-4", 5120, width = 1920, height = 1080)) == "the three monitors have to be of one size, and they are 2560x1440, 2560x1440, 1920x1080")
    val notInRow = ArraySeq(monitor("above", 2560, y = -1440), monitor("lower", 5120, y = 12), monitor("apart", 5200), monitor("over", 5000))
    for (last <- notInRow) assert(refusal(three(0), three(1), last).contains("side by side at one height"), last.name)
    assert(refusal(three :+ monitor("DP-6", 7680)*).contains("4 monitors stand in a row"))
    assert(refusal(three(0), three(1), monitor("a", 5200), monitor("b", 9000)).startsWith("no three of the 4 monitors"))
    assert(new MonitorDesk(three, three(0), canSpan = false).refusal.nn.contains("Wayland"))
  }

  test("a window is over three monitors when it is wider than two and a half of them, whatever its height; a flat one on another desk is not") {
    val desk = new MonitorDesk(three, three(1))
    assert(ArraySeq(7680, 6500).forall(desk.isOverThree) && !ArraySeq(5120, 2560, 1920, 0).exists(desk.isOverThree))
    assert(!new MonitorDesk(three.take(2), three(0)).isOverThree(5120) && !new MonitorDesk(three.take(1), three(0)).isOverThree(7680))
    assert(!new MonitorDesk(ArraySeq.empty, null).isOverThree(7680))
    val apart = monitor("HDMI-0", 9000)
    assert(!new MonitorDesk(three :+ apart, apart).isOverThree(7680))
  }

  test("three that a driver joins are one of 48:9: its full screen is over all of them; a single one of 32:9 is one") {
    val joined = monitor("Surround", 0, width = 7680, widthM = 1.791)
    val desk = new MonitorDesk(ArraySeq(joined), joined)
    assert(desk.isJoined && desk.refusal.nn.contains("full screen is on all of them"))
    assert(desk.isOverThree(7680) && desk.isOverThree(7600) && !desk.isOverThree(2560))
    assert(Math.abs(desk.guess.width - 0.597) < 1e-12 && desk.guess.hiddenPixels == 0 && desk.guess.count == MonitorCount.Auto)
    assert(desk.text == "Surround: 2560x1440, 27.0 inches each, three joined by the driver")
    val flat = monitor("Odyssey", 0, width = 5120, widthM = 1.193)
    val ofOne = new MonitorDesk(ArraySeq(flat), flat)
    assert(!ofOne.isJoined && !ofOne.isOverThree(5120) && ofOne.guess.width == 1.193)
  }

  test("a driver that corrects frames tells their pixels by the width of the whole, and so how wide the frames are") {
    for ((width, height, hidden) <- ArraySeq((7680 + 170, 1440, 85), (5760 + 120, 1080, 60), (7680, 1440, 0), (3 * 2560, 1080, 0), (3 * 1920, 1200, 0))) {
      val joined = monitor("Surround", 0, width = width, height = height, widthM = 1.8)
      val guess = new MonitorDesk(ArraySeq(joined), joined).guess
      assert(guess.hiddenPixels == hidden, s"$width x $height")
      if (hidden > 0) assert(Math.abs(2 * guess.frame - hidden * guess.width / ((width - 2 * hidden) / 3)) < 1e-12)
    }
  }

  test("a monitor tells its width; none, or nonsense, is that of a usual one, and the rest is a usual desk") {
    def guess(widthM: Double): MonitorRig = {
      val own = monitor("DP-0", 0, widthM = widthM)
      new MonitorDesk(ArraySeq(own), own).guess
    }
    assert(guess(0.597) == MonitorRig(width = 0.597))
    for (nonsense <- ArraySeq(0.0, 0.016, 0.16, 40.0)) assert(guess(nonsense) == MonitorRig())
    assert(new MonitorDesk(ArraySeq.empty, null).guess == MonitorRig())
    assert(MonitorRig().leftTurn == MonitorRig().rightTurn && MonitorRig().leftTurn > 0.5 && MonitorRig().frame > 0)
  }

  test("the numbers of the three have one name, whichever the window is on; those that were kept under another of them are found") {
    val names = ArraySeq("DP-2, 597x336 mm", "DP-0, 597x336 mm", "DP-4, 597x336 mm")
    for (own <- three) assert(new MonitorDesk(three, own).names == names)
    assert(new MonitorDesk(three, three(2)).ownName.nn == "DP-4, 597x336 mm")
    assert(new MonitorDesk(three.take(2), three(0)).names == ArraySeq("DP-0, 597x336 mm"))
    val alike = three.map(_.copy(name = "Generic"))
    val numbered = alike.zipWithIndex.map((monitor, i) => monitor.copy(handle = i + 1))
    assert(new MonitorDesk(numbered, numbered(0)).names == ArraySeq("Generic, 597x336 mm (2)", "Generic, 597x336 mm", "Generic, 597x336 mm (3)"))
    val none = new MonitorDesk(ArraySeq.empty, null)
    assert(none.names.isEmpty && none.ownName == null && none.text.isEmpty)
  }

  test("the monitors are listed as a player knows them, and one without a size says so") {
    val desk = new MonitorDesk(three.take(2) :+ monitor("TV", 5120, widthM = 0, heightM = 0), three(0))
    assert(desk.text == "DP-0: 2560x1440, 27.0 inches\nDP-2: 2560x1440, 27.0 inches\nTV: 2560x1440, of no told size")
  }
}
