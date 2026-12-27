package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanDevice

import scala.collection.immutable.ArraySeq

class BlendedSuite extends MaterialSuite {
  private def middle(draws: PlainDraws, things: PlainThing*)(using VulkanDevice): Radiance = {
    drawn(draws, cameraOf(32, 32), 32, 32, samples = 4, things*).nits(16, 16)
  }

  private def requireSame(found: Radiance, expected: Radiance): Unit = {
    for ((a, b) <- ArraySeq(found.r -> expected.r, found.g -> expected.g, found.b -> expected.b)) assert(Math.abs(a - b) < 2, s"$found, $expected")
  }

  private def mixed(a: Radiance, b: Radiance, share: Double): Radiance = {
    Radiance(a.r + (b.r - a.r) * share, a.g + (b.g - a.g) * share, a.b + (b.b - a.b) * share)
  }

  deviceTest("in a mist a thing that is there by a share is that share of the same thing whole and the rest of what is behind it") {
    withDraws(new Mist) { draws =>
      val wall = TestShapes.wall(8)
      val far = draws.thing(wall, glowing("far", color = LinearColor(0, 1, 0)), ahead(12))
      val near = glowing("near", color = LinearColor(1, 0, 0)).copy(roughness = 1)
      val behind = middle(draws, far)
      val whole = middle(draws, draws.thing(wall, near, ahead(5)), far)
      assert(behind.g > 400 && whole.r > 600 && whole.b > 50)
      for (share <- ArraySeq(0.0, 0.3, 1.0)) {
        val blended = near.copy(state = MaterialState.Blended, opacity = share)
        requireSame(middle(draws, draws.thing(wall, blended, ahead(5)), far), mixed(behind, whole, share))
      }
    }
  }

  deviceTest("glass that is cut out is there where its picture is and is glass there") {
    withDraws(dark) { draws =>
      val wall = TestShapes.wall(8)
      val far = draws.thing(wall, glowing("far", color = LinearColor(0, 1, 0)), ahead(12))
      val glass = Material("pane", MaterialState.CutOut(0.5), transmission = 1, emission = LinearColor(glow, 0, 0))

      def through(alpha: Int): Radiance = {
        middle(draws, draws.thing(wall, glass.copy(baseColorMap = TestShapes.plain(s"alpha $alpha", 255, 255, 255, alpha = alpha)), ahead(5)), far)
      }

      val clear = middle(draws, draws.thing(wall, glass.copy(state = MaterialState.Opaque), ahead(5)), far)
      assert(clear.g > 0.8 * glow && clear.g < 0.99 * glow && Math.abs(clear.r - glow) < 2)
      requireSame(through(200), clear)
      requireSame(through(50), Radiance(0, glow, 0))
    }
  }

  private val pane = Material("pane", transmission = 1, roughness = 0.1, doubleSided = true)

  /** about the vertical */
  private def turned(angle: Double, distance: Double): Placement = {
    Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0, distance)).geometric(Pga3dRotor(Math.cos(angle / 2), 0, Math.sin(angle / 2), 0)))
  }

  deviceTest("clear glass takes from what is behind it the share it reflects, a twentieth straight on and more and more aslant, and two panes take it twice") {
    withDraws(dark) { draws =>
      val wall = TestShapes.wall(8)
      val far = draws.thing(wall, glowing("far"), ahead(20))

      def through(angles: Double*): Double = {
        val panes = angles.zipWithIndex.map((angle, i) => draws.thing(TestShapes.wall(6), pane, turned(angle, distance = 10 - 5 * i)))
        middle(draws, (far +: panes)*).g / glow
      }

      for (angle <- ArraySeq(0.0, 0.6, 1.0, 1.2, 1.4)) {
        val reflected = 0.04 + 0.96 * Math.pow(1 - Math.cos(angle), 5)
        info(f"$angle%.1f rad: ${through(angle)}%.3f, by Fresnel ${1 - reflected}%.3f")
        assert(Math.abs(through(angle) - (1 - reflected)) < 0.03)
        assert(Math.abs(through(angle + Math.PI) - through(angle)) < 1e-3, "from behind")
      }
      assert(Math.abs(through(0, 0.6) - through(0) * through(0.6)) < 2e-3)
      assert(Math.abs(middle(draws, far, draws.thing(wall, pane.copy(baseColor = LinearColor(0.2, 0.2, 0.2)), ahead(10))).g / glow - 0.2 * through(0)) < 2e-3)
    }
  }

  deviceTest("the glint of the sun on glass is that on black lacquer, far over white paper beside it, whatever is seen through; from both sides") {
    val behindTheEye = new PlainEnvironment(black, black, DirectionalLight(Pga3dVector(0, 0, -1), Illuminance(100_000, 100_000, 100_000)))
    withDraws(behindTheEye) { draws =>
      val wall = TestShapes.wall(8)

      def seen(material: Material, at: Placement = ahead(5)): Double = middle(draws, draws.thing(wall, material, at)).g

      val paper = seen(Material("paper", roughness = 1))
      val glint = seen(pane)
      assert(Math.abs(glint / seen(pane.copy(transmission = 0, baseColor = LinearColor.black)) - 1) < 1e-3)
      assert(Math.abs(glint / seen(pane, turned(Math.PI, distance = 5)) - 1) < 1e-3)
      assert(paper > 25_000 && glint > 50 * paper, s"$glint, $paper")
    }
  }

  deviceTest("the inner side of a pane mirrors no sky: nothing is brighter through it than without it, and its outer side is that of a pane of one side, bit for bit") {
    val sky = Radiance(glow, glow, glow)
    withDraws(new PlainEnvironment(sky, sky, dark.sun)) { draws =>
      val wall = TestShapes.wall(6)

      def picture(behind: Double, panes: PlainThing*): HdrTestPixels = {
        val lamp = Material("lamp", emission = LinearColor(behind, behind, behind), baseColor = LinearColor.black, roughness = 1)
        drawn(draws, cameraOf(32, 32), 32, 32, samples = 4, draws.thing(TestShapes.wall(60), lamp, ahead(20)) +: panes*)
      }

      for (roughness <- ArraySeq(0.05, 0.8); angle <- ArraySeq(0.0, 0.6, 1.2, 1.45); behind <- ArraySeq(0.0, glow)) {
        val glass = pane.copy(roughness = roughness)
        val without = picture(behind).nits(16, 16).g
        val inner = picture(behind, draws.thing(wall, glass, turned(angle + Math.PI, distance = 8))).nits(16, 16).g
        val outer = picture(behind, draws.thing(wall, glass, turned(angle, distance = 8)))
        val ofOneSide = picture(behind, draws.thing(wall, glass.copy(doubleSided = false), turned(angle, distance = 8)))
        assert(inner < without && inner > 0.3 * without, s"$roughness, $angle rad: $inner of $without")
        assert(outer.nits(16, 16).g > inner + 0.02 * glow, s"$roughness, $angle rad")
        assert(outer.all.forall((x, y) => (0 until 3).forall(channel => outer.texel(x, y, channel) == ofOneSide.texel(x, y, channel))))
      }
    }
  }

  deviceTest("a pane that is half clear loses on its inner side what it mirrors by half, and an opaque thing nothing") {
    val sky = Radiance(glow, glow, glow)
    withDraws(new PlainEnvironment(sky, sky, dark.sun)) { draws =>
      def lost(transmission: Double): Double = {
        val glass = Material("glass", MaterialState.Blended, doubleSided = true, LinearColor.black, transmission = transmission, roughness = 0.1)
        def seen(angle: Double): Double = middle(draws, draws.thing(TestShapes.wall(6), glass, turned(angle, distance = 8))).g
        (seen(1.2) - seen(1.2 + Math.PI)) / seen(1.2)
      }

      for (transmission <- ArraySeq(0.0, 0.5, 1.0)) assert(Math.abs(lost(transmission) - transmission) < 0.01)
    }
  }

  deviceTest("under a sky equal everywhere no glass is brighter than the sky, and clear glass is as bright") {
    val sky = Radiance(glow, glow, glow)
    withDraws(new PlainEnvironment(sky, sky, dark.sun)) { draws =>
      val wall = TestShapes.wall(6)
      for {
        transmission <- ArraySeq(0.0, 0.5, 1.0)
        opacity <- ArraySeq(0.5, 1.0)
        color <- ArraySeq(LinearColor.white, LinearColor(0.2, 0.5, 0.9))
        metallic <- ArraySeq(0.0, 0.5)
        roughness <- ArraySeq(0.1, 0.8)
        angle <- ArraySeq(0.0, 0.8, 1.4)
      } {
        val glass = Material("glass", MaterialState.Blended, doubleSided = true, color, opacity, transmission = transmission, metallic = metallic, roughness = roughness)
        val seen = middle(draws, draws.thing(wall, glass, turned(angle, distance = 8)))
        val brightest = Math.max(seen.r, Math.max(seen.g, seen.b)) / glow
        assert(brightest < 1.005, s"$glass, $angle rad")
        if (color == LinearColor.white && metallic == 0) assert(brightest > 0.98, s"$glass, $angle rad")
        if (color != LinearColor.white) assert(seen.r / glow < 0.95, s"$glass, $angle rad")
      }
    }
  }
}
