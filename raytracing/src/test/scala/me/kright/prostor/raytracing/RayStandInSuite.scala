package me.kright.prostor.raytracing

import me.kright.prostor.model.{ColorStream, LinearColor, SurfaceStream}

import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class RayStandInSuite extends AnyFunSuite {
  test("a colour as dark as wet earth is kept in the bytes of a vertex within a fiftieth of its brightest part, and with it the metres up and the share of the sky") {
    given Arena = Arena.ofAuto().nn
    val (surface, colors) = (SurfaceStream.allocate(1), ColorStream.allocate(1))
    for (color <- Seq(LinearColor(0.02, 0.012, 0.006), LinearColor(0.046, 0.090, 0.026), LinearColor(0.80, 0.82, 0.86), LinearColor.black, LinearColor.white)) {
      RayStandIn.write(surface, colors, vertex = 0, color, up = 1.25, sky = 0.5)
      // as `standInSurface` does
      val kept = colors.color(0) * (colors.alpha(0) * colors.alpha(0))
      val most = Math.max(color.r, Math.max(color.g, color.b))
      for ((was, is) <- Seq(color.r -> kept.r, color.g -> kept.g, color.b -> kept.b)) assert(Math.abs(is - was) <= 0.02 * most + 1e-5)
      assert(surface.u(0) == 1.25 && surface.v(0) == 0.5)
    }
  }
}
