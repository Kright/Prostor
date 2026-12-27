package me.kright.prostor.monitors

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{DisplayArea, Displays}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class MonitorRigSuite extends AnyFunSuite {
  private val rig = MonitorRig(MonitorCount.Three, width = 0.6, distance = 0.7, leftTurn = 0.9, rightTurn = 0.4, frame = 0.01, eyesRight = 0.05, eyesUp = 0.1)
  private val whole = ArraySeq(DisplayArea(0, 0, 7680, 1440))

  test("sides alike are a row; heights follow from the pixels, of one window or of three") {
    val alike = rig.copy(rightTurn = 0.9, eyesRight = 0, eyesUp = 0)
    val row = Displays.row(3, width = 0.6, height = 0.6 * 1440 / 2560, distance = 0.7, turn = 0.9, gap = 0.02)
    for (windows <- ArraySeq(whole, whole(0).columns(3)); (own, other) <- alike.displays(windows).screens.zip(row.screens); (x, y) <- ArraySeq((-1, -1), (1, 1), (0, 1)))
      assert((own.pointAt(x, y) - other.pointAt(x, y)).norm < 1e-12)
    assert(alike.copy(count = MonitorCount.One).displays(whole(0).columns(3)).screens.size == 3)
    val one = MonitorRig(width = 0.6).displays(ArraySeq(DisplayArea(0, 0, 200, 100))).screens
    assert(one.size == 1 && Math.abs(one(0).halfUp.norm - 0.15) < 1e-12)
  }

  test("each side has its own angle, and the eyes their place before the middle: right of it, so it lies to the left") {
    val Seq(left, middle, right) = rig.displays(whole).screens.toSeq: @unchecked
    assert((middle.center - Pga3dPoint(0.05, -0.1, 0.7)).norm < 1e-12)
    assert(Math.abs((left.pointAt(1, 0) - middle.pointAt(-1, 0)).norm - 0.02 * Math.cos(0.45)) < 1e-12)
    assert(Math.abs((middle.pointAt(1, 0) - right.pointAt(-1, 0)).norm - 0.02 * Math.cos(0.2)) < 1e-12)
    for ((side, turn) <- ArraySeq(left -> 0.9, right -> 0.4)) {
      assert(Math.abs((side.halfRight antiDotI middle.halfRight) / 0.09 - Math.cos(turn)) < 1e-12)
      assert(side.center.z < middle.center.z)
    }
  }

  test("a desk of three monitors of 23.8 inches: 139 degrees are seen, two frames of 8 mm meet at the corner") {
    val turn = Math.toRadians(30.2)
    val desk = MonitorRig(MonitorCount.Three, width = 0.526, distance = 0.541, leftTurn = turn, rightTurn = turn, frame = 0.008, eyesUp = 0.048)
    val screens = desk.displays(whole).screens
    val (middle, right) = (screens(1), screens(2))
    assert(Math.abs(2 * Math.toDegrees(Math.atan(middle.halfUp.norm / middle.center.z)) - 30.6) < 0.05)
    val corner = middle.pointAt(1, 0) + middle.halfRight.normalizedByNorm * 0.008
    assert((corner + right.halfRight.normalizedByNorm * 0.008 - right.pointAt(-1, 0)).norm < 1e-12)
    val last = right.pointAt(1, 0)
    assert(Math.abs(2 * Math.toDegrees(Math.atan2(-last.x, last.z)) - 139) < 0.5)
  }

  test("any rig that may be told can be looked through") {
    val random = new Random(1)
    for (_ <- 0 until 1000) {
      val width = random.between(0.1, 3.0)
      def turn = if (random.nextInt(4) == 0) Math.PI / 2 else random.between(0.0, Math.PI / 2)
      val any = MonitorRig(MonitorCount.Three, width, distance = random.between(0.1, 5.0), turn, turn, random.between(0.0, 0.15), eyesRight = random.between(-0.4, 0.4) * width,
        eyesUp = random.between(-1.0, 1.0), hiddenPixels = random.nextInt(1000))
      val size = DisplayArea(0, 0, random.between(3, 8000), random.between(1, 2000))
      val areas = any.displays(ArraySeq(size)).partsOf(ArraySeq(size))
      assert(any.displays(ArraySeq(size)).viewpoint(Pga3dMotor.id, areas).groups.size == 3)
    }
  }

  test("pixels that a driver hides lie between the pictures, of one window alone") {
    val hiding = rig.copy(hiddenPixels = 85)
    val window = ArraySeq(DisplayArea(0, 0, 7680 + 170, 1440))
    assert(hiding.displays(window).partsOf(window) == ArraySeq(DisplayArea(0, 0, 2560, 1440), DisplayArea(2645, 0, 2560, 1440), DisplayArea(5290, 0, 2560, 1440)))
    assert(hiding.displays(window).screens == rig.displays(whole).screens)
    assert(hiding.displays(window).hidden(window, most = 64).isEmpty && rig.displays(whole).hidden(whole, most = 64).size == 2)
    assert(hiding.displays(whole(0).columns(3)).hiddenPixels == 0 && hiding.copy(count = MonitorCount.One).displays(window).partsOf(window) == window)
  }

  test("a corner of each monitor is a corner of its part of the window, for eyes in any place and any look, told by a ruler or moved to a field of view") {
    val random = new Random(2)
    for (i <- 0 until 200) {
      val hidden = if (i % 2 == 0) 0 else 40
      val any = MonitorRig(MonitorCount.Three, width = random.between(0.4, 1.0), distance = random.between(0.4, 1.0), leftTurn = random.between(0.0, 1.5), rightTurn = random.between(0.0, 1.5),
        frame = random.between(0.0, 0.03), eyesRight = random.between(-0.1, 0.1), eyesUp = random.between(-0.2, 0.2), hiddenPixels = hidden)
      val window = DisplayArea(0, 0, 3 * 1280 + 2 * hidden, 720)
      val displays = if (i % 3 == 0) any.displaysAt(random.between(0.2, 1.8), ArraySeq(window)) else any.displays(ArraySeq(window))
      val pose = Pga3dTranslator.addVector(Pga3dVector(3, 2, 1)).geometric(Pga3dRotor.rotation(from = Pga3dVector(0, 0, 1),
        to = Pga3dVector(random.between(-1.0, 1.0), random.between(-1.0, 1.0), random.between(0.1, 1.0)).normalizedByNorm))
      val viewpoint = displays.viewpoint(pose, ArraySeq(window))
      assert(viewpoint.groups.map(group => (group.x, group.width)) == ArraySeq.tabulate(3)(k => (k * (1280 + hidden), 1280)))
      for ((group, screen) <- viewpoint.groups.zip(displays.screens); (side, up) <- ArraySeq((-1, 1), (1, 1), (-1, -1), (1, -1))) {
        val place = group.cameras(0).placeOf(pose.sandwich(screen.pointAt(side, up)).toPointUnsafe).get
        assert(Math.abs(place.x - (side + 1) / 2) < 1e-9 && Math.abs(place.y - (1 - up) / 2) < 1e-9)
      }
    }
  }

  test("three in line without frames are one wide picture; eyes to the right of the middle, or above it, shift it and turn nothing") {
    val line = MonitorRig(MonitorCount.Three, leftTurn = 0, rightTurn = 0, frame = 0, eyesRight = 0.1, eyesUp = 0.05)
    val screens = line.displays(whole).screens
    val one = Displays.row(count = 1, width = 1.8, height = 0.6 * 1440 / 2560, distance = 0.7).screens(0)
    val shift = Pga3dVector(0.1, -0.05, 0)
    assert((screens(0).pointAt(-1, 1) - (one.pointAt(-1, 1) + shift)).norm < 1e-12 && (screens(2).pointAt(1, -1) - (one.pointAt(1, -1) + shift)).norm < 1e-12)
    assert(screens.zip(screens.drop(1)).forall((left, right) => (left.pointAt(1, 0) - right.pointAt(-1, 0)).norm < 1e-12))
  }

  test("a field of view is had by moving the eyes: the middle picture has that angle, one monitor or three, and the desk is the same") {
    for (count <- MonitorCount.values; fovY <- ArraySeq(0.05, 0.44, 1.0, 2.5)) {
      val desk = MonitorRig(count, width = 0.6, leftTurn = 0.9, rightTurn = 0.9, frame = 0.01)
      val screens = desk.displaysAt(fovY, whole, isOverThree = true).screens
      val middle = screens(screens.size / 2)
      assert(Math.abs(2 * Math.atan(middle.halfUp.norm / middle.center.z) - fovY) < 1e-12)
      val moved = middle.center.z - 0.7
      for ((own, other) <- screens.zip(desk.displays(whole, isOverThree = true).screens)) assert((own.center - other.center - Pga3dVector(0, 0, moved)).norm < 1e-12)
    }
  }

  test("a scale that is told holds for a program of any look, one for one monitor and one for three; zoom is of what is told, or of the program's angle") {
    def height(displays: Displays): Double = {
      val middle = displays.screens(displays.screens.size / 2)
      middle.halfUp.norm / middle.center.z
    }
    val untold = MonitorRig(width = 0.6, distance = 0.7)
    for (isThree <- ArraySeq(true, false)) {
      val told = untold.withScale(isThree, 0.5)
      assert(Math.abs(height(told.displays(whole, isThree)) - 2 * height(untold.displays(whole, isThree))) < 1e-12)
      assert(told.displaysAt(0.3, whole, isThree) == told.displays(whole, isThree) && told.displaysAt(0.3, whole, !isThree) == untold.displaysAt(0.3, whole, !isThree))
      for (rig <- ArraySeq(told, untold)) assert(Math.abs(height(rig.displaysAt(0.6, whole, isThree, zoom = 2)) - height(rig.displaysAt(0.6, whole, isThree)) / 2) < 1e-12)
      val halfHeight = untold.displays(whole, isThree).screens(0).halfUp.norm
      assert(Math.abs(height(untold.withScale(isThree, untold.scaleAt(0.9, halfHeight)).displays(whole, isThree)) - Math.tan(0.45)) < 1e-12)
    }
  }

  test("a window over three monitors has three displays by itself, another one; a player who has told the count keeps it") {
    def count(rig: MonitorRig, isOverThree: Boolean): Int = rig.displays(whole, isOverThree).screens.size
    assert(count(MonitorRig(), isOverThree = true) == 3 && count(MonitorRig(), isOverThree = false) == 1)
    for (isOverThree <- ArraySeq(true, false)) {
      assert(count(MonitorRig(MonitorCount.One), isOverThree) == 1 && count(MonitorRig(MonitorCount.Three), isOverThree) == 3)
    }
  }

  test("the middle monitor is the middle of the window, with pixels that a driver hides and without") {
    def middle(rig: MonitorRig, width: Int): DisplayArea = {
      val window = ArraySeq(DisplayArea(0, 0, width, 1440))
      rig.displays(window).middleOf(window)
    }
    assert(middle(rig, 7680) == DisplayArea(2560, 0, 2560, 1440))
    assert(middle(rig.copy(hiddenPixels = 85), 7680 + 170) == DisplayArea(2645, 0, 2560, 1440))
    assert(middle(rig.copy(count = MonitorCount.One), 7680) == DisplayArea(0, 0, 7680, 1440))
  }

  test("the size on a box is the width of a picture and back: 27 inches are 598 mm at 16:9 and 632 at 64:27") {
    assert(Math.abs(MonitorRig.widthOf(27, 16.0 / 9) - 0.5977) < 1e-4 && Math.abs(MonitorRig.widthOf(27, 64.0 / 27) - 0.6319) < 1e-4)
    for (aspect <- ArraySeq(0.5625, 1.25, 3.56)) assert(Math.abs(MonitorRig.inchesOf(MonitorRig.widthOf(31.5, aspect), aspect) - 31.5) < 1e-12)
  }

  test("what a tape measure says of each monitor follows: the sides of a round desk are as far as the middle, with the eyes right before them") {
    val round = MonitorRig(MonitorCount.Three, width = 0.6, distance = 0.7, leftTurn = 2 * Math.atan(0.31 / 0.7), rightTurn = 2 * Math.atan(0.31 / 0.7), frame = 0.01)
    val displays = round.displays(whole)
    for (screen <- displays.screens) {
      val seen = SeenMonitor.of(screen)
      assert(Math.abs(seen.toMiddle - 0.7) < 1e-12 && Math.abs(seen.toPlane - 0.7) < 1e-12 && Math.abs(seen.right) < 1e-12)
      assert(Math.abs(seen.angle - 2 * Math.atan(0.3 / 0.7)) < 1e-12)
    }
    assert(Math.abs(SeenMonitor.angleOfAll(displays) - (4 * Math.atan(0.31 / 0.7) + 2 * Math.atan(0.3 / 0.7))) < 1e-12)

    val aside = SeenMonitor.of(MonitorRig(eyesRight = 0.1, eyesUp = 0.2).displays(whole).screens(0))
    assert(Math.abs(aside.right - 0.1) < 1e-12 && Math.abs(aside.up - 0.2) < 1e-12 && Math.abs(aside.toPlane - 0.7) < 1e-12)
    val behind = MonitorRig(MonitorCount.Three, width = 0.9, distance = 0.3, leftTurn = 1.4, rightTurn = 1.4)
    assert(SeenMonitor.angleOfAll(behind.displays(whole)) > Math.PI)
  }

  test("a rig comes back from its text; what is none is refused by name") {
    val told = rig.copy(width = 0.55, distance = 0.55, leftTurn = 0.7, hiddenPixels = 85, frame = 0.012, scaleOfOne = 0.48, scaleOfThree = 1)
    assert(MonitorRig().productIterator.zip(told.productIterator).forall((default, own) => !Option(default).equals(Option(own))))
    assert(rig.text.contains("scaleOfOne = none\n") && MonitorRig.parse(rig.text) == rig)
    assert(MonitorRig.parse(told.text) == told && MonitorRig.parse("wings = 2") == MonitorRig() && MonitorRig.parse("") == MonitorRig())
    def refusal(body: => Unit): String = intercept[IllegalArgumentException](body).getMessage
    assert(refusal(rig.copy(distance = 0)) == "a rig: distance is from 0.1 to 5.0, not 0.0")
    assert(refusal(rig.copy(frame = Double.NaN)).contains("frame") && refusal(rig.copy(rightTurn = 2)).contains("rightTurn") && refusal(rig.copy(eyesRight = 0.3)).contains("eyesRight") && refusal(rig.copy(scaleOfThree = 0)).contains("scaleOfThree"))
    for (line <- ArraySeq("frame = wide", "width = NaN", "count = 2", "count = 1", "count = 3", "hiddenPixels = 1.5", "scaleOfOne = NaN")) assert(refusal(MonitorRig.parse(line)) == s"a rig: $line")
  }

  test("a file is read; a number out of its limits is brought within them and the rest stays") {
    val before = "count = Three\nwidth = 0.526\ndistance = 0.541\nleftTurn = 0.527\nrightTurn = 0.527\nframe = 0.008\neyesRight = 0.0\neyesUp = 0.048\nhiddenPixels = 0"
    assert(MonitorRig.parse(before) == MonitorRig(MonitorCount.Three, 0.526, 0.541, 0.527, 0.527, 0.008, eyesRight = 0, eyesUp = 0.048))
    assert(MonitorRig.parse("count = One").count == MonitorCount.One)
    val wild = MonitorRig.parse("width = 90\ndistance = 0\nleftTurn = -1\nrightTurn = 9\nframe = 1\neyesRight = -50\neyesUp = 7\nhiddenPixels = 99999\nscaleOfOne = 0\nscaleOfThree = 1e9")
    assert(wild == MonitorRig(width = 3, distance = 0.1, leftTurn = 0, rightTurn = Math.PI / 2, frame = 0.15, eyesRight = -3 * 0.4, eyesUp = 1, hiddenPixels = 1000, scaleOfOne = 0.01, scaleOfThree = 100))
    assert(MonitorRig.parse("eyesUp = 7\nwidth = 0.55") == MonitorRig(width = 0.55, eyesUp = 1))
  }
}
