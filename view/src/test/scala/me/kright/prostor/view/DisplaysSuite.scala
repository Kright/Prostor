package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class DisplaysSuite extends AnyFunSuite {
  private val window = ArraySeq(DisplayArea(0, 0, 7681, 1440))

  /** the unit direction through a point of a display, 0 to 1 from its top left corner */
  private def towards(group: ViewGroup, x: Double, y: Double): Pga3dVector = group.cameras(0).towards(x, y).normalizedByNorm

  private def angleToTheRight(direction: Pga3dVector, pose: Pga3dMotor = Pga3dMotor.id): Double =
    Math.atan2(-direction.antiDotI(pose.axisX), direction.antiDotI(pose.axisZ))

  private def seamsAgree(viewpoint: Viewpoint): Boolean =
    viewpoint.groups.zip(viewpoint.groups.drop(1)).forall { (left, right) =>
      ArraySeq(0.0, 0.3, 0.5, 1.0).forall(y => (towards(left, 1, y) - towards(right, 0, y)).norm < 1e-9)
    }

  test("displays given by angles or by monitors in a row show one world: at a seam both look the same way, wherever the viewer is") {
    val random = new Random(8)
    for (_ <- 0 until 100) {
      val pose = TestCameras.pose(random, limit = 1e5)
      val fan = Displays.fan(ArraySeq(-1.5, -0.6, 0.4, 0.7, 1.6), fovY = 0.7)
      val row = Displays.row(count = random.between(2, 6), width = 0.6, height = 0.34, distance = 0.7, turn = random.between(0.0, 0.9))
      val head = Pga3dPoint(random.between(-0.1, 0.1), random.between(-0.1, 0.1), random.between(-0.1, 0.05))
      assert(seamsAgree(fan.viewpoint(pose, window)))
      assert(seamsAgree(row.viewpoint(pose, window)))
      assert(seamsAgree(row.copy(head = head).viewpoint(pose, window)))
    }
  }

  test("a fan covers the angles it is given; the middle display has the height asked for") {
    val edges = ArraySeq(-1.5, -0.5, 0.5, 1.5)
    val groups = Displays.fan(edges, fovY = 0.6).viewpoint(Pga3dMotor.id, window).groups
    for ((group, i) <- groups.zipWithIndex) {
      assert(Math.abs(angleToTheRight(towards(group, 0, 0.5)) - edges(i)) < 1e-12)
      assert(Math.abs(angleToTheRight(towards(group, 1, 0.5)) - edges(i + 1)) < 1e-12)
    }
    val view = groups(1).cameras(0).window
    assert(Math.abs(Math.atan(view.top) - 0.3) < 1e-12 && Math.abs(Math.atan(view.bottom) + 0.3) < 1e-12)
  }

  test("a row of three: the middle straight ahead at its distance, the others turned to the viewer, a gap of two borders between the pictures") {
    val screens = Displays.row(3, width = 0.6, height = 0.34, distance = 0.7, turn = 1.0, gap = 0.02).screens
    def left(screen: Pga3dRectangle): Pga3dPoint = screen.pointAt(-1, 0)
    def right(screen: Pga3dRectangle): Pga3dPoint = screen.pointAt(1, 0)
    assert((screens(1).center - Pga3dPoint(0, 0, 0.7)).norm < 1e-12 && Math.abs(screens(1).halfRight.x + 0.3) < 1e-12)
    assert(left(screens(0)).x > right(screens(0)).x && left(screens(0)).z < right(screens(0)).z && right(screens(2)).z < left(screens(2)).z)
    // two borders of 0.01 that meet at an angle of 1 radian
    val betweenPictures = 0.02 * Math.cos(0.5)
    assert(Math.abs((left(screens(1)) - right(screens(0))).norm - betweenPictures) < 1e-12)
    assert(Math.abs((left(screens(2)) - right(screens(1))).norm - betweenPictures) < 1e-12)
    assert(screens.forall(screen => Math.abs(screen.halfRight.norm - 0.3) < 1e-12 && Math.abs(screen.halfUp.norm - 0.17) < 1e-12))
  }

  /** monitors with frames, of several sizes and as tall as wide pixels, before a head that is not in the middle */
  private def desk(random: Random): (displays: Displays, areas: ArraySeq[DisplayArea]) = {
    val row = Displays.row(3, width = 0.6, height = 0.3375, distance = 0.7, turn = random.between(0.0, 1.1), gap = random.between(0.004, 0.06))
    val sizes = ArraySeq.fill(3)(random.between(0.7, 1.0))
    val screens = row.screens.zip(sizes).map((screen, size) => screen.copy(halfRight = screen.halfRight * size, halfUp = screen.halfUp * size))
    val head = Pga3dPoint(random.between(-0.1, 0.1), random.between(-0.1, 0.1), random.between(-0.1, 0.1))
    (Displays(screens, head), DisplayArea.row(sizes.map(size => ((2560 * size).toInt, (1440 * size).toInt))))
  }

  private def hides(screen: Pga3dRectangle, head: Pga3dPoint, direction: Pga3dVector): Boolean = {
    val normal = screen.normalizedNormal
    val away = (screen.center - head).antiDotI(normal) / direction.antiDotI(normal)
    val fromCenter = head + direction * away - screen.center
    away > 0 && Math.abs(fromCenter.antiDotI(screen.halfRight)) < screen.halfRight.normSquare && Math.abs(fromCenter.antiDotI(screen.halfUp)) < screen.halfUp.normSquare
  }

  test("what is hidden between two monitors is drawn once, up to the border from each of them, whatever their sizes and wherever the head is") {
    val random = new Random(4)
    for (_ <- 0 until 200) {
      val (displays, areas) = desk(random)
      val strips = displays.hidden(areas, most = 40)
      val (from, to) = (displays.screens(0).pointAt(1, 0), displays.screens(1).pointAt(-1, 0))
      for (_ <- 0 until 50) {
        val direction = displays.screens(random.nextInt(3)).pointAt(random.between(-1.4, 1.4), random.between(-1.0, 1.0)) - displays.head
        assert((displays.screens ++ strips.map(_.screen)).count(hides(_, displays.head, direction)) <= 1)
        val share = random.nextDouble()
        val tallest = displays.screens.take(2).map(_.halfUp).maxBy(_.norm)
        val between = from + (to - from) * share + tallest * random.between(-0.99, 0.99) - displays.head
        val pixels = (to - from).norm / 0.6 * 2560
        val isDrawn = strips.exists(strip => hides(strip.screen, displays.head, between))
        if (Math.min(share, 1 - share) * pixels < 39) assert(isDrawn)
        if (Math.min(share, 1 - share) * pixels > 41 / 0.7) assert(!isDrawn)
      }
      for (strip <- strips) assert(strip.width <= 80 && strip.screen.halfRight.norm * 2 / strip.width > 0.6 / 2560 * (1 - 1e-3), "none is finer than a monitor")
    }
  }

  test("nothing is hidden without a border, where pictures meet, or by a gap of less than a pixel") {
    val areas = window(0).columns(3)
    def hidden(gap: Double, most: Int): Int = Displays.row(3, width = 0.6, height = 0.34, distance = 0.7, turn = 0.8, gap = gap).hidden(areas, most).size
    assert(hidden(gap = 0.02, most = 0) == 0 && hidden(gap = 0, most = 64) == 0 && hidden(gap = 0.0002, most = 64) == 0)
    assert(hidden(gap = 0.02, most = 64) == 2 && hidden(gap = 0.02, most = 16) == 4)
    assert(Displays.fan(ArraySeq(-1.5, -0.6, 0.4, 0.7, 1.6), fovY = 0.7).hidden(window, 64).isEmpty)
  }

  test("a straight line goes on straight over the frames: each point of it is on the way from the head to the place on a monitor that shows it") {
    val random = new Random(5)
    for (_ <- 0 until 100) {
      val (displays, areas) = desk(random)
      val pose = TestCameras.pose(random, limit = 1e3)
      val groups = displays.viewpoint(pose, areas).groups
      val head = pose.sandwich(displays.head).toPointUnsafe
      def behind(screen: Pga3dRectangle): Pga3dPoint =
        displays.head + (screen.pointAt(random.between(-0.9, 0.9), random.between(-0.9, 0.9)) - displays.head) * random.between(5.0, 50.0)

      val (from, to) = (behind(displays.screens(0)), behind(displays.screens(2)))
      val across = (0 to 200).flatMap { i =>
        val towards = pose.sandwich(from + (to - from) * (i / 200.0)).toPointUnsafe - head
        groups.indices.filter(display => hides(pose.sandwich(displays.screens(display)), head, towards)).map { display =>
          val shown = TestCameras.pictured(groups(display).cameras(0), head + towards, origin = head)
          val onMonitor = pose.sandwich(displays.screens(display)).pointAt(2 * shown.x - 1, 1 - 2 * shown.y) - head
          assert((towards.normalizedByNorm - onMonitor.normalizedByNorm).norm < 1e-9)
          display
        }
      }
      assert(across.distinct.size >= 2)
    }
  }

  test("two monitors in a row have their seam straight ahead, and ratios alone matter while the head is at zero") {
    val pair = Displays.row(2, width = 3, height = 2, distance = 2, turn = 0.5).viewpoint(Pga3dMotor.id, window)
    assert(Math.abs(angleToTheRight(towards(pair.groups(0), 1, 0.5))) < 1e-12)
    val larger = Displays.row(2, width = 300, height = 200, distance = 200, turn = 0.5).viewpoint(Pga3dMotor.id, window)
    for (i <- 0 until 2; x <- Seq(0.0, 0.4, 1.0)) assert((towards(pair.groups(i), x, 0.2) - towards(larger.groups(i), x, 0.2)).norm < 1e-12)
  }

  test("one display is a symmetric camera along +z of the pose, of the angle asked for") {
    val pose = TestCameras.pose(new Random(9), limit = 100)
    val viewpoint = Displays.single(fovY = 1.0, aspect = 1.6).copy(near = 0.03).viewpoint(pose, ArraySeq(DisplayArea(0, 0, 1280, 800)))
    val camera = viewpoint.groups(0).cameras(0)
    assert((camera.eye - pose.origin).norm < 1e-9 && (camera.towards(0.5, 0.5) - pose.axisZ).norm < 1e-9 && camera.near == 0.03)
    assert(Math.abs(camera.window.top - Math.tan(0.5)) < 1e-9 && Math.abs(camera.window.right - 1.6 * Math.tan(0.5)) < 1e-9)
    assert(angleToTheRight(camera.towards(0.9, 0.5), pose) > 0)
  }

  test("one window is cut into columns without a hole or an overlap; windows of their own keep their sizes, from left to right") {
    val columns = DisplayArea(10, 5, 1000, 80).columns(3)
    assert(columns == ArraySeq(DisplayArea(10, 5, 333, 80), DisplayArea(343, 5, 333, 80), DisplayArea(676, 5, 334, 80)))
    val areas = DisplayArea.row(ArraySeq((2560, 1440), (1920, 1080), (100, 50)))
    assert(areas == ArraySeq(DisplayArea(0, 0, 2560, 1440), DisplayArea(2560, 0, 1920, 1080), DisplayArea(4480, 0, 100, 50)))
    val groups = Displays.row(3, 1, 1, 1).viewpoint(Pga3dMotor.id, areas).groups
    assert(groups.map(group => DisplayArea(group.x, group.y, group.width, group.height)) == areas)
  }

  test("what makes no displays is refused by name") {
    def refusal(body: => Unit): String = intercept[IllegalArgumentException](body).getMessage.nn
    val three = Displays.row(3, 1, 1, 1)
    assert(refusal(three.viewpoint(Pga3dMotor.id, window(0).columns(2))).contains("3 displays for 2 windows"))
    assert(refusal(Displays.fan(ArraySeq(0.5, -0.5), fovY = 1)).contains("from left to right: 0.5, -0.5"))
    assert(refusal(Displays.fan(ArraySeq(0.5), fovY = 1)).contains("edges of displays"))
    assert(refusal(three.copy(head = Pga3dPoint(0, 0, 2)).viewpoint(Pga3dMotor.id, window)).contains("the eye is not in front of the screen"))
  }
}
