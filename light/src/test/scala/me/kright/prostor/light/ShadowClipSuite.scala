package me.kright.prostor.light

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.matrix.{*, given}
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dMatrix4d, Pga3dViewMatrix4d, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.light.shadow.{LampMap, PreciseBox, ShadowTile, SunAxes, SunBoxMap}
import me.kright.prostor.light.sun.SunMap
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.{SceneSuite, ViewKind}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.util.Random

/** What maps of shadows look through, against the matrices of the library. */
class ShadowClipSuite extends SceneSuite {
  private val random = new Random(1)

  /** one who stands at the near side of the map and looks along the light sees it as `orthographic` of what is before them, where z is below 0 */
  private def requireAsLibrary(clip: ArrayView2dFlat[Double], towards: Pga3dVector, up: Pga3dVector): Unit = {
    val size = Pga3dVector(2 / rowOf(clip, 0).norm, 2 / rowOf(clip, 1).norm, 1 / rowOf(clip, 2).norm)
    val near = Pga3dMatrix4d.multiplyAffine(clip.inverted, Pga3dPoint(0, 0, 1))
    val box = Pga3dAABB(Pga3dPoint(-size.x / 2, -size.y / 2, -size.z), Pga3dPoint(size.x / 2, size.y / 2, 0))
    val expected = Pga3dViewMatrix4d.orthographic(box) * Pga3dViewMatrix4d.view(near, forward = -towards, up)
    assert(clip.equalsWithEps(expected, 1e-9), s"${clip.show} is not ${expected.show}")
  }

  private def rowOf(clip: ArrayView2dFlat[Double], row: Int): Pga3dVector = Pga3dVector(clip(row, 0), clip(row, 1), clip(row, 2))

  private def towardsLight(): Pga3dVector = TestCameras.vector(random, 1).normalizedByNorm

  test("the map of the sun for a box looks along the light, its middle in the middle of the box") {
    for (_ <- 0 until 100) {
      val center = Pga3dPoint(300, 1, -700) + TestCameras.vector(random, 100)
      val place = Placement.at(center.x, center.y, center.z, random.between(-3.0, 3.0), scale = 2, random.between(-1.0, 1.0), random.between(-1.0, 1.0))
      val box = new PreciseBox(number = 0, mostLamps = 0)
      box.ask(node = null, stand = 0, place, Pga3dAABB(Pga3dPoint(-1, -0.7, -2), Pga3dPoint(1, 0.7, 2)), priority = 0)
      box.follow(center, pixelAngle = 1e-3, finestTexel = 1e-3)
      val towards = towardsLight()
      val map = new SunBoxMap(0)
      map.take(ShadowTile(page = 0, level = 3, code = 0))
      map.turn(box, towards)
      map.drawNow()
      val clip = identityMatrix(4)
      map.writeClip(clip)
      requireAsLibrary(clip, towards, up = rowOf(clip, 1))
      assert((Pga3dMatrix4d.multiplyAffine(clip, center) - Pga3dPoint(0, 0, 0.5)).norm < 1e-9)
    }
  }

  deviceTest("each part of a level of the sun looks along the light, the depth as `depthOf` has it") {
    withScope { scope =>
      val map = scope(new SunMap(number = 0, side = 256))
      for (_ <- 0 until 20) {
        val eye = Pga3dPoint(300, 1, -700) + TestCameras.vector(random, 100)
        val axes = new SunAxes(towardsLight())
        map.place(axes, texel = 0.05, ViewKind.Shadow, eye)
        map.takeStale()
        assert(map.rectangles.size > 0)
        for (i <- 0 until map.rectangles.size) {
          val clip = identityMatrix(4)
          map.writeClip(map.rectangles, i, clip)
          requireAsLibrary(clip, axes.towards, up = -axes.down)
          assert(Math.abs(Pga3dMatrix4d.multiplyAffine(clip, eye).z - map.depthOf(eye)) < 1e-9)
        }
      }
    }
  }

  test("a face of a lamp looks from the lamp along its axis, the depth 1 at the near side and 0 at the reach") {
    val cube = Seq((Pga3dVector(1, 0, 0), Pga3dVector(0, 0, 1)), (Pga3dVector(-1, 0, 0), Pga3dVector(0, 0, -1)), (Pga3dVector(0, 1, 0), Pga3dVector(1, 0, 0)),
      (Pga3dVector(0, -1, 0), Pga3dVector(-1, 0, 0)), (Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0)), (Pga3dVector(0, 0, -1), Pga3dVector(0, -1, 0)))
    for (i <- 0 until 200) {
      val lamp = Pga3dPoint(300, 1, -700) + TestCameras.vector(random, 100)
      val (axis, tangent, reach) = (towardsLight(), random.between(0.1, 3.0), random.between(1.0, 200.0))
      val map = new LampMap
      map.side = 256
      map.faces = if (i % 2 == 0) 1 else 6
      map.aim(lamp.x, lamp.y, lamp.z, reach, axis.x, axis.y, axis.z, if (map.faces == 1) tangent else 1)
      for (face <- 0 until map.faces) {
        map.stale(face).add(0, 0, map.side, map.side)
        val clip = identityMatrix(4)
        map.writeClip(face, clip)
        val (ahead, down) = if (map.faces == 1) (axis, Pga3dVector(0, 0, 0) - rowOf(clip, 1)) else cube(face)
        val half = map.side / 2 / map.perX
        val near = (Pga3dMatrix4d.multiply(clip.inverted, Pga3dPoint(0, 0, 1)).toPoint - lamp).antiDotI(ahead)
        val steep = near * reach / (reach - near)
        val expected = Pga3dViewMatrix4d.perspective(Pga3dViewWindow(left = -half, right = half, bottom = -half, top = half), steep) * Pga3dViewMatrix4d.view(lamp, ahead, up = -down)
        for (column <- 0 until 4) expected(2, column) -= expected(3, column) * steep / reach
        assert(clip.equalsWithEps(expected, 1e-9 * reach), s"${clip.show} is not ${expected.show}, face $face of ${map.faces}")
        assert(near > 0 && near <= reach / 2)
        assert(Math.abs(Pga3dMatrix4d.multiply(clip, lamp + ahead * reach).toVectorUnsafe.z) < 1e-9 * reach)
      }
    }
  }
}
