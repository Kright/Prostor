package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector

import org.scalatest.funsuite.AnyFunSuite

class ProjectorLensSuite extends AnyFunSuite {
  private def up(degrees: Double): Pga3dVector = Pga3dVector(0, Math.sin(Math.toRadians(degrees)), Math.cos(Math.toRadians(degrees)))

  /** all of it is under the axis */
  private def cutoff(way: Pga3dVector): Double = 1000 * Math.clamp(-way.y / 0.002, 0.0, 1.0)

  private val lens = new ProjectorLens(cutoff)

  test("over a cutoff it is blue, then violet, under it yellow, and far from it nothing changes") {
    val (blue, violet, yellow) = (lens.color(up(0.4)), lens.color(up(0.12)), lens.color(up(-0.4)))
    assert(blue.b > 13 && blue.r < 0.1 && blue.g < 0.1)
    assert(violet.b > violet.r && violet.r > 3 * violet.g)
    assert(yellow.b < 0.9 * yellow.r && Math.abs(yellow.r - yellow.g) < 0.1)
    assert(lens.candela(up(-1)) == 1000 && lens.candela(up(0.7)) == 0)
    val white = lens.color(up(-1))
    assert(Math.abs(white.r - 1) < 1e-9 && Math.abs(white.b - 1) < 1e-9)
  }

  test("light is bent apart and none is lost") {
    val steps = -200 to 200
    assert(Math.abs(steps.map(i => lens.candela(up(0.01 * i))).sum / steps.map(i => cutoff(up(0.01 * i))).sum - 1) < 1e-3)
  }

  test("a lens that does not bend leaves the beam as it is") {
    val flat = new ProjectorLens(cutoff, bend = 0)
    for (i <- -20 to 20) assert(Math.abs(flat.candela(up(0.05 * i)) - cutoff(up(0.05 * i))) < 1e-9)
    intercept[IllegalArgumentException](new ProjectorLens(cutoff, bend = -1))
  }
}
