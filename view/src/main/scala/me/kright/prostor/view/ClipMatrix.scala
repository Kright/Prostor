package me.kright.prostor.view

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.ExactArith
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dVector}

/** The products of `Pga3dViewMatrix4d` written into a matrix there is, and its planes: the library makes objects, and a warm frame has to make none. Measured in `DESIGN.md`, "The two places of
 * conventions". All is `inline`: a call that HotSpot does not inline makes objects of what is given. */
private[prostor] object ClipMatrix {
  /** `perspective(window, near) * view(eye, ahead, up)`; the axes are unit vectors at right angles.
   *
   * @param depthOfFar `near / far`, all depths are less by it; the library sees to infinity, that is 0 */
  inline def writePerspective(into: ArrayView2dFlat[Double], right: Pga3dVector, up: Pga3dVector, ahead: Pga3dVector, eye: Pga3dPoint, window: Pga3dViewWindow, near: Double, depthOfFar: Double): Unit = {
    writePerspective(into, right.x, right.y, right.z, up.x, up.y, up.z, ahead.x, ahead.y, ahead.z, eye.x, eye.y, eye.z,
      perX = 2.0 / window.width, perY = 2.0 / window.height,
      asideX = -(window.right + window.left) / window.width, asideY = -(window.top + window.bottom) / window.height, near, depthOfFar)
  }

  /** The same by numbers, for what is called a few times a frame: HotSpot leaves the vectors of such a call, 1.4 KB a frame of lamps.
   *
   * @param perX   two over the width of the window
   * @param asideX the middle of the window is as many halves of it to the left of the axis */
  inline def writePerspective(into: ArrayView2dFlat[Double], rightX: Double, rightY: Double, rightZ: Double, upX: Double, upY: Double, upZ: Double, aheadX: Double, aheadY: Double, aheadZ: Double,
                              eyeX: Double, eyeY: Double, eyeZ: Double, perX: Double, perY: Double, asideX: Double, asideY: Double, near: Double, depthOfFar: Double): Unit = {
    val rightW = -(rightX * eyeX + rightY * eyeY + rightZ * eyeZ)
    val upW = -(upX * eyeX + upY * eyeY + upZ * eyeZ)
    val aheadW = -(aheadX * eyeX + aheadY * eyeY + aheadZ * eyeZ)
    writeRow(into, 0, sum(perX, rightX, asideX, aheadX), sum(perX, rightY, asideX, aheadY), sum(perX, rightZ, asideX, aheadZ), sum(perX, rightW, asideX, aheadW))
    writeRow(into, 1, sum(perY, upX, asideY, aheadX), sum(perY, upY, asideY, aheadY), sum(perY, upZ, asideY, aheadZ), sum(perY, upW, asideY, aheadW))
    // 0 less it is not -0
    writeRow(into, 2, 0.0 - aheadX * depthOfFar, 0.0 - aheadY * depthOfFar, 0.0 - aheadZ * depthOfFar, near + (0.0 - aheadW * depthOfFar))
    writeRow(into, 3, aheadX, aheadY, aheadZ, aheadW)
  }

  /** `orthographic(box) * view(zero, -towards, up)`; the axes are unit vectors at right angles.
   *
   * @param box metres from the zero of the world along `right`, `up` and `towards` */
  inline def writeOrthographic(into: ArrayView2dFlat[Double], right: Pga3dVector, up: Pga3dVector, towards: Pga3dVector, box: Pga3dAABB): Unit = {
    val (width, height, range) = (box.max.x - box.min.x, box.max.y - box.min.y, box.max.z - box.min.z)
    val (perX, perY, perZ) = (2.0 / width, 2.0 / height, 1.0 / range)
    writeRow(into, 0, right.x * perX, right.y * perX, right.z * perX, -(box.max.x + box.min.x) / width)
    writeRow(into, 1, up.x * perY, up.y * perY, up.z * perY, -(box.max.y + box.min.y) / height)
    writeRow(into, 2, towards.x * perZ, towards.y * perZ, towards.z * perZ, -box.min.z / range)
    writeRow(into, 3, 0, 0, 0, 1)
  }

  /** The preimage of the clip plane `sign * row + shift * w`, its normal a unit vector: the far one has the shift 0. At infinity it is not normalized: the far one of a view that has no far side. */
  inline def side(clip: ArrayView2dFlat[Double], inline row: Int, inline sign: Double, inline shift: Double = 1): Pga3dPlane = {
    val x = sign * clip(row, 0) + shift * clip(3, 0)
    val y = sign * clip(row, 1) + shift * clip(3, 1)
    val z = sign * clip(row, 2) + shift * clip(3, 2)
    val w = sign * clip(row, 3) + shift * clip(3, 3)
    val steepness = Math.sqrt(x * x + y * y + z * z)
    val scale = if (steepness == 0) 1.0 else 1 / steepness
    Pga3dPlane(x * scale, y * scale, z * scale, w * scale)
  }

  /** `antiDotI` with a place */
  inline def along(axis: Pga3dVector, x: Double, y: Double, z: Double): Double = axis.x * x + axis.y * y + axis.z * z

  private inline def sum(per: Double, across: Double, aside: Double, along: Double): Double = ExactArith.fma(aside, along, ExactArith.fma(per, across, 0.0))

  private inline def writeRow(into: ArrayView2dFlat[Double], inline row: Int, x: Double, y: Double, z: Double, w: Double): Unit = {
    into(row, 0) = x
    into(row, 1) = y
    into(row, 2) = z
    into(row, 3) = w
  }
}
