package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice}

import scala.collection.immutable.ArraySeq

class SpecularAntiAliasingSuite extends MaterialSuite {
  private val side = 64
  /** where the plane mirrors the eye */
  private val sun = DirectionalLight(Pga3dVector(0, 0.96, -0.28), Illuminance(60_000, 60_000, 60_000))
  private val environment = new PlainEnvironment(Radiance(3000, 3000, 3000), Radiance(1500, 1500, 1500), sun)
  private val frames = 12
  private val distance = 40.0

  /** What a camera sees of a plane that moves by a part of a pixel a frame.
   *
   * @return `flicker` is how far a pixel is from its mean over the frames, as a share of the mean of the picture */
  private def watched(compiler: ShaderCompiler, mesh: Mesh, material: Material, finer: Int = 1)(using VulkanDevice): (nits: Double, flicker: Double) = {
    withScope { scope =>
      val draws = scope(new PlainDraws(compiler, environment))
      // the thing fills the picture at any distance
      val fovY = 1.2 / distance
      val seen = ArraySeq.tabulate(frames) { i =>
        val pixel = fovY * distance / side
        val shift = Pga3dVector(pixel * ((i * 0.618) % 1.0), pixel * ((i * 0.382) % 1.0), 0)
        val at = Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0, distance) + shift).geometric(Pga3dRotor.rotation(Pga3dVector.y, Pga3dVector(0, 0.6, -0.8))))
        val pixels = drawn(draws, cameraOf(side * finer, side * finer, fovY), side * finer, side * finer, samples = 4, draws.thing(mesh, material, at))
        pixels.all.map((x, y) => pixels.nits(x, y).g)
      }
      val means = seen.transpose.map(_.sum / frames)
      val nits = means.sum / means.size
      val squares = for (frame <- seen; (value, mean) <- frame.zip(means)) yield (value - mean) * (value - mean)
      (nits = nits, flicker = Math.sqrt(squares.sum / squares.size) / nits)
    }
  }

  deviceTest("a shiny surface whose bumps are 5 pixels holds still as it moves by parts of a pixel") {
    val bumps = MeshShapes.terrain(cells = 200, minX = -1.5, minZ = -1.5, side = 3, (x, z) => 0.004 * Math.sin(70 * x + 3 * Math.sin(5 * z)) * Math.cos(64 * z))
    val material = Material("lacquer", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = 0.15)
    val without = new RewritingCompiler(glsl, "widenedRoughness(s.roughness, dFdx(at.normal), dFdy(at.normal))", "s.roughness")
    val still = watched(glsl, bumps, material)
    val bare = watched(without, bumps, material)
    assert(without.rewritten == 5)
    val fine = watched(without, bumps, material, finer = 8)
    info(f"a pixel is off its mean by ${still.flicker}%.2f, without the widening by ${bare.flicker}%.2f; ${still.nits / fine.nits}%.2f as bright as from near")
    assert(still.flicker < 0.4 && still.flicker < bare.flicker / 8)
    assert(still.nits / fine.nits > 0.65 && still.nits / fine.nits < 1.1)
  }

  deviceTest("a normal map whose bumps are less than a pixel does not become a mirror of the sun, by the roughness that its mips have got, and is still") {
    val texels = 512
    val map = RawImage("waves", texels, texels) { (x, y) =>
      val lean = (at: Int) => Math.round(127.5 + 40 * Math.sin(2 * Math.PI * at * 100 / texels + 2 * Math.sin(0.05 * (x + y)))).toInt
      lean(x) << 16 | lean(y) << 8 | 0xff0000ff
    }
    val plane = MeshShapes.terrain(cells = 2, minX = -1.5, minZ = -1.5, side = 3, (_, _) => 0)
    val source = Material("water", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = 0.15, normalMap = TestParts.texture(map))
    val part = ModelImport.prepare(Model(plane, source), _.run(), ImportSettings(compress = false)).root.parts(0)
    val bare = part.material.copy(surfaceMap = null, roughness = 0.15)
    val still = watched(glsl, part.mesh, part.material)
    val wrong = watched(glsl, part.mesh, bare)
    val fine = watched(glsl, part.mesh, bare, finer = 16)
    info(f"${still.nits / fine.nits}%.2f as bright as from near, without the roughness ${wrong.nits / fine.nits}%.2f; a pixel is off its mean by ${still.flicker}%.2f")
    assert(still.nits / fine.nits > 0.7 && still.nits / fine.nits < 1.7 && wrong.nits / fine.nits > 20)
    assert(still.flicker < 0.1)
  }
}
