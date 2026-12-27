package me.kright.prostor.view

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.matrix.{*, given}
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dMatrix4d, Pga3dViewMatrix4d}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class ClipMatrixSuite extends AnyFunSuite {
  private val random = new Random(1)

  private def zeroClip(): ArrayView2dFlat[Double] = Matrix4d(new Array[Double](16))

  test("a view with perspective is that of the library") {
    for (_ <- 0 until 2000) {
      val seen = TestCameras.camera(random, limit = 1000)
      val clip = zeroClip()
      ClipMatrix.writePerspective(clip, seen.axisRight, seen.axisUp, seen.axisForward, seen.eye, seen.window, seen.near, depthOfFar = 0)
      val expected = Pga3dViewMatrix4d.perspective(seen.window, seen.near) * Pga3dViewMatrix4d.view(seen.eye, seen.forward, seen.up)
      assert(clip.data.sameElements(expected.data), s"${clip.show} is not ${expected.show}")
    }
  }

  test("a view without perspective is that of the library") {
    for (_ <- 0 until 2000) {
      val seen = TestCameras.camera(random, limit = 1)
      val box = Pga3dAABB(Seq.fill(2)(Pga3dPoint(0, 0, 0) + TestCameras.vector(random, 1000)))
      val clip = zeroClip()
      ClipMatrix.writeOrthographic(clip, seen.axisRight, seen.axisUp, -seen.axisForward, box)
      val expected = Pga3dViewMatrix4d.orthographic(box) * Pga3dViewMatrix4d.view(Pga3dPoint(0, 0, 0), seen.forward, seen.up)
      assert(clip.data.sameElements(expected.data), s"${clip.show} is not ${expected.show}")
    }
  }

  test("the sides of a view are the planes of the library, and the far one of an endless view is at infinity") {
    for (i <- 0 until 2000) {
      val seen = TestCameras.camera(random, limit = 1000)
      val clip = (if (i % 2 == 0) seen else seen.fromAfar(random.between(1.0, 100.0))).toClip(Pga3dPoint(0, 0, 0))
      val sides = Seq(ClipMatrix.side(clip, 0, 1), ClipMatrix.side(clip, 0, -1), ClipMatrix.side(clip, 1, 1), ClipMatrix.side(clip, 1, -1),
        ClipMatrix.side(clip, 2, -1), ClipMatrix.side(clip, 2, 1, shift = 0))
      for ((side, plane) <- sides.zip(Pga3dViewMatrix4d.clipPlanes)) {
        val expected = Pga3dMatrix4d.preimage(clip, plane)
        assert(side == (if (expected.bulkNormSquare > 0) expected.normalizedByBulk else expected))
      }
      assert((sides.last.bulkNormSquare == 0) == (i % 2 == 0))
    }
  }
}
