package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.model.{Mesh, SeenArea, SolidMesh}
import me.kright.prostor.scene.TestShapes
import me.kright.prostor.vulkan.VulkanDevice

import org.scalactic.Tolerance

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class LensSuite extends GlslDeviceSuite, Tolerance {
  private val ahead = Pga3dVector(0, 0, 1)

  private def glow(direction: Pga3dVector): Double = 1000 * Math.pow(0.6 + 0.4 * direction.x, 2)

  private def withLens(mesh: Arena ?=> Mesh, beam: Beam, samples: Int = 4, displays: Int = 1)(body: TestLens => Unit)(using VulkanDevice): Unit = {
    Using.resource(Arena.ofShared()) { arena =>
      Using.resource(new TestLens(glsl, mesh(using arena), beam, samples, displays))(body)
    }
  }

  private def ball(using Arena): Mesh = TestShapes.sphere(rings = 48)

  /** across x */
  private def disc(using Arena): Mesh = SolidMesh.cylinder("disc", radius = 1, length = 0.02, sides = 64)

  for (samples <- ArraySeq(4, 1)) {
    deviceTest(s"the sum of light is that of the candela to 5 % from 20 pixels across to a tenth of one, of a ball and of a disc seen aslant: $samples samples") {
      val sizes = ArraySeq(0.1, 0.5, 1.0, 2.0, 3.0, 4.0, 4.5, 5.0, 5.5, 6.0, 6.5, 7.0, 7.5, 8.0, 10.0, 14.0, 20.0)
      val ways = ArraySeq(Pga3dVector(1, 0, 0), Pga3dVector(1, 0.5, 0), Pga3dVector(1, 0.3, 1.2))
      for ((mesh, name) <- ArraySeq[(Arena ?=> Mesh, String)]((ball, "ball"), (disc, "disc"))) {
        withLens(mesh, Beam.around(glow), samples) { lens =>
          for (way <- ways) {
            val expected = glow(way.normalizedByNorm)
            val shares = sizes.map(size => size -> lens.candela(size, way) / expected)
            assert(shares.forall((_, share) => share === 1.0 +- 0.05), s"$name, $way: $shares")
          }
        }
      }
    }
  }

  deviceTest("far away there is the point alone, near by the lens alone, without points the lens has all") {
    withLens(ball, Beam.point(1000)) { lens =>
      def ofLens(across: Double, lampPixels: Double = 4): Double = lens.candela(across, ahead, lampPixels, hasPoints = false) / 1000

      assert(ofLens(0.5) == 0 && ofLens(3.9) == 0)
      assert(ofLens(6) === 0.5 +- 0.03)
      assert(ofLens(8.1) === 1.0 +- 0.03 && lens.candela(8.1, ahead) / 1000 === ofLens(8.1) +- 1e-3)
      assert(ofLens(3, lampPixels = 1) === 1.0 +- 0.05 && ofLens(1.5, lampPixels = 1) === 0.5 +- 0.1)
      assert(ofLens(4, lampPixels = 0) === 1.0 +- 0.05 && lens.candela(4, ahead, lampPixels = 0) / 1000 === ofLens(4, lampPixels = 0) +- 1e-3)
    }
  }

  deviceTest("a lens glows where its beam goes and is dark behind it, near and far, the same on each display") {
    withLens(ball, Beam.cone(1000, inner = 0.5, outer = 0.8), displays = 2) { lens =>
      for (across <- Seq(12.0, 6.0, 1.0)) {
        assert(lens.candela(across, ahead) === 1000.0 +- 50.0)
        assert(lens.candela(across, Pga3dVector(0, 1, 0)) == 0 && lens.candela(across, Pga3dVector(0, 0.01, -1)) == 0)
      }
    }
  }

  deviceTest("a lens has the colour that its beam has towards the eye, near and far") {
    def color(way: Pga3dVector): LampColor = LampColor.like(1 + 0.8 * way.x, 1, 1 - 0.8 * way.x)

    withLens(ball, Beam.around(_ => 1000, side = 129, color = color)) { lens =>
      for (across <- Seq(12.0, 1.0); way <- Seq(Pga3dVector(1, 0, 0), Pga3dVector(-0.8, 0, 0.6), ahead)) {
        val expected = color(way)
        val found = Seq(lens.candela(across, way, channel = _.r), lens.candela(across, way), lens.candela(across, way, channel = _.b)).map(_ / 1000)
        for ((share, of) <- found.zip(Seq(expected.r, expected.g, expected.b))) assert(share === of +- 0.05 * (of + 0.2), s"$across, $way: $found")
      }
    }
  }

  deviceTest("a flat lens seen from its side is no brighter than ten times what it is from the front") {
    withLens(disc, Beam.point(1000)) { lens =>
      assert(lens.area.z < 0.05 && lens.area.x === SeenArea.disc(2).z +- 0.01)
      assert(lens.candela(20, Pga3dVector(1, 0, 0)) === 1000.0 +- 30.0)
      assert(lens.candela(20, Pga3dVector(0.05, 1, 0)) < 900)
    }
  }

  deviceTest("a lens whose lamp is not in the list is dark, and an empty list of lamps draws nothing") {
    withLens(ball, Beam.point(1000)) { lens =>
      for (across <- Seq(12.0, 1.0); count <- Seq(0, 1)) assert(lens.candela(across, ahead, count = count) == 0)
    }
  }
}
