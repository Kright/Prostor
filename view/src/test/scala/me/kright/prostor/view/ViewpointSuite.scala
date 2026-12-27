package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.view.TestCameras.pictured
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class ViewpointSuite extends AnyFunSuite {
  private val camera = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6)
  private val wide = ViewGroup(camera, x = 0, y = 0, width = 1280, height = 800)
  private val fine = ViewGroup(camera, x = 1280, y = 0, width = 2560, height = 1600)

  test("the origin is the position in whole metres, below zero too") {
    assert(Viewpoint(Pga3dPoint(-0.5, 1e5 + 0.9, 7), ArraySeq(wide)).origin == Pga3dPoint(-1, 1e5, 7))
  }

  test("pixelAngle is the angle between the rays of neighbouring pixels at the axis, of the finest display") {
    val angle = Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(wide, fine)).pixelAngle
    val neighbours = camera.towards(0.5, 0.5).normalizedByNorm - camera.towards(0.5, 0.5 + 1.0 / 1600).normalizedByNorm
    assert(Math.abs(angle / neighbours.norm - 1) < 1e-6)
    assert(Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(fine, wide)).pixelAngle == angle)
  }

  test("from afar the position and the angles of its eye stay; sizes in the picture are those of the distance") {
    val near = Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(wide, fine))
    val afar = near.fromAfar(20)
    assert(afar.position == near.position && afar.pixelAngle == near.pixelAngle && afar.groupsOfEye == near.groups)
    val metres = (Pga3dPoint(0, 0, 20) - afar.sizesFrom).norm * afar.sizeAngle
    assert(Math.abs(metres / (20 * near.pixelAngle) - 1) < 1e-9)
    assert(near.sizesFrom == near.position && near.sizeAngle == near.pixelAngle)
    assert(afar.fromAfar(5) == near.fromAfar(5))
    for ((group, wider) <- afar.groups.zip(near.withBorder(8).fromAfar(20).groups)) {
      val place = Pga3dPoint(1, 2, 25)
      val (shown, withBorder) = (pictured(group.cameras(0), place), pictured(wider.cameras(0), place))
      assert(Math.abs(group.x + shown.x * group.width - wider.x - withBorder.x * wider.width) < 1e-6)
    }
    assert(intercept[IllegalArgumentException](afar.withBorder(8)).getMessage.nn.contains("a border is made before the view from afar"))
  }

  test("a viewpoint without a display and a group without a camera are refused by name") {
    assert(intercept[IllegalArgumentException](Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq.empty[ViewGroup])).getMessage.nn.contains("a Viewpoint without a ViewGroup"))
    assert(intercept[IllegalArgumentException](ViewGroup(ArraySeq.empty[Camera], 0, 0, 1, 1)).getMessage.nn.contains("a ViewGroup without a camera"))
  }

  test("a position that has no whole metres in Int is refused: NaN, infinity, over 2^31 m") {
    for (x <- ArraySeq(Double.NaN, Double.PositiveInfinity, 3e9, -3e9)) {
      val message = intercept[IllegalArgumentException](Viewpoint(Pga3dPoint(0, x, 0), ArraySeq(wide))).getMessage.nn
      assert(message.contains("a Viewpoint at") && message.contains("within 2^31 m of zero"), message)
    }
    assert(Viewpoint(Pga3dPoint(-2147483648.0, 2147483647.5, 0), ArraySeq(wide)).origin == Pga3dPoint(-2147483648.0, 2147483647.0, 0))
  }

  test("a view with the origin of another has it, a border or not, and is refused over 1000 m from it") {
    val main = Viewpoint(Pga3dPoint(3e5 + 0.7, 2, -7.5), ArraySeq(wide))
    val rear = Viewpoint(Pga3dPoint(3e5 - 3.2, 2, -7.5), ArraySeq(fine)).withOriginOf(main)
    assert(rear.origin == main.origin && rear.withBorder(10).origin == main.origin && rear.position == Pga3dPoint(3e5 - 3.2, 2, -7.5))
    assert(intercept[IllegalArgumentException](Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(fine)).withOriginOf(main)).getMessage.nn.contains("from 0 to 1000 m"))
  }

  test("a border is outside of all groups, each pixel of before shows what it did, by every camera") {
    val both = ViewGroup(ArraySeq(camera, camera.copy(window = Pga3dViewWindow(-0.9, 0.7, -0.4, 0.5))), x = 40, y = 40, width = 64, height = 48)
    val group = Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(both)).withBorder(10).groups(0)
    assert((group.x, group.y, group.width, group.height) == (30, 30, 84, 68))
    for ((before, after) <- both.cameras.zip(group.cameras); (x, y) <- ArraySeq((40.0, 40.0), (104.0, 88.0), (61.5, 70.5))) {
      val ray = before.towards((x - both.x) / both.width, (y - both.y) / both.height)
      assert((ray - after.towards((x - group.x) / group.width, (y - group.y) / group.height)).norm < 1e-12)
    }
  }

  test("where groups touch there is no border, in a row, in a column, of unequal height and at a corner") {
    def widened(groups: ViewGroup*): Seq[(Int, Int, Int, Int)] =
      Viewpoint(Pga3dPoint(0, 0, 0), groups.to(ArraySeq)).withBorder(5).groups.map(group => (group.x, group.y, group.width, group.height))
    def at(x: Int, y: Int, width: Int = 100, height: Int = 100): ViewGroup = ViewGroup(camera, x, y, width, height)

    assert(widened(at(5, 5), at(105, 5, height = 60), at(205, 5)) == Seq((0, 0, 105, 110), (105, 0, 100, 70), (205, 0, 105, 110)))
    assert(widened(at(5, 5), at(5, 105)) == Seq((0, 0, 110, 105), (0, 105, 110, 105)))
    assert(widened(at(5, 5), at(105, 105)) == Seq((0, 0, 105, 105), (105, 105, 105, 105)))
  }

  test("two groups with a place between them take half of it each, or the border if that is less") {
    def edges(gap: Int, pixels: Int): Seq[(Int, Int)] = {
      val groups = ArraySeq(ViewGroup(camera, 20, 20, 100, 100), ViewGroup(camera, 120 + gap, 20, 100, 100))
      Viewpoint(Pga3dPoint(0, 0, 0), groups).withBorder(pixels).groups.map(group => (group.x, group.x + group.width))
    }
    assert(edges(gap = 9, pixels = 20) == Seq((0, 124), (125, 249)) && edges(gap = 50, pixels = 20) == Seq((0, 140), (150, 290)))
  }

  test("a rectangle without pixels, that of a minimized window, is refused") {
    for ((width, height) <- ArraySeq((0, 0), (1280, 0), (0, 800), (-1280, 800))) {
      val message = intercept[IllegalArgumentException](ViewGroup(camera, 0, 0, width, height)).getMessage.nn
      assert(message.contains(s"a ViewGroup of $width x $height pixels"), message)
    }
  }
}
