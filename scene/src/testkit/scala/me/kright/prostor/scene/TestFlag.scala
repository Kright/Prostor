package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.Mesh

import java.lang.foreign.Arena

object TestFlag {
  /** flat at rest, looks along -z */
  def mesh(using Arena): Mesh = TestShapes.wall(2, cells = 40)

  /** @param height metres
   *  @param phase  radians */
  def wave(flag: LiveMesh, height: Double, phase: Double): Unit = {
    for (i <- FastRange(flag.positions.size)) {
      val x = flag.positions.x(i)
      flag.positions.set(i, x, flag.positions.y(i), height * Math.sin(5 * x + phase))
      flag.surface.setNormal(i, 5 * height * Math.cos(5 * x + phase), 0, -1)
    }
  }
}
