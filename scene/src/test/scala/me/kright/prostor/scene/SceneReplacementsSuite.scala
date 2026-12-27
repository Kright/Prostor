package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.*
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

final case class OwnLight(nits: Radiance, dimming: Float) derives GpuStruct

/** A text of a program in place of a piece of the shaders of a scene reaches all of them that have the piece. */
class SceneReplacementsSuite extends SceneSuite, ReadmeListings {
  private val eye = Pga3dPoint(0, 0, 0)
  private val types = ArraySeq(TestTypes.colored, TestTypes.waving)

  private def textOf(name: String): String = SceneGlsl.shaders(PlainEnvironment.glsl).flatMap(_.pieces).find(_.name == name).get.text

  private def withReplaced[T](environment: Environment, lods: LodRule[?], replacements: GlslReplacement*)(body: Scene => T)(using VulkanDevice): T = {
    val compiler = new ReplacingCompiler(glsl, replacements.to(ArraySeq))
    val result = withScope(scope => body(scope(new Scene(compiler, environment, HdrPicture.formats(), lods, types, small))))
    assert(compiler.unused.isEmpty)
    result
  }

  /** @param shareOfSecond how much of the sphere the coarse version has */
  private def twoVersions(shareOfSecond: Double): Mesh = {
    val sphere = TestShapes.sphere(rings = 24, color = LinearColor(0.9, 0.5, 0.2))
    MeshShapes.withLods(sphere, MeshLod(0, sphere.indices.size, 0), MeshLod(0, (sphere.indices.size / 3 * shareOfSecond).toInt * 3, 0.5))
  }

  /** a row of spheres of all that has shaders of its own: opaque, cut-out and blended, still and moving */
  private def row(scene: Scene, shift: Double, shareOfSecond: Double = 0.5): Unit = {
    val mesh = twoVersions(shareOfSecond)
    val kinds = for (slot <- ArraySeq(null, MaterialSlot("colored", Map.empty, Map.empty), MaterialSlot("waving", Map("metres" -> 0.2), Map.empty));
                     state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5), MaterialState.Blended)) yield Material(s"$slot $state", state, slot = slot)
    for ((material, i) <- kinds.zipWithIndex) scene.add(scene.load(Model(mesh, material)), ahead(14, x = 2.2 * i - 7 + shift))
  }

  for (samples <- ArraySeq(1, 4); wanted <- ArraySeq(0.0, 0.5, 1.0)) {
    deviceTest(s"the place of a vertex: in the depth and in the colour of every material, $samples samples a pixel, at the version $wanted") {
      val viewpoint = looking(eye, 320, 80)
      val moved = textOf("position").replace("stand.metres", "stand.metres + ivec3(2, 0, 0)")
      def seen(scene: Scene, shift: Double): HdrTestPixels = {
        row(scene, shift)
        drawn(scene, viewpoint, samples)
      }

      val asTold = withReplaced(daylight, new OneVersion(wanted), new GlslReplacement("position", moved))(seen(_, shift = 0))
      requireEqual(asTold, withScene(daylight, new OneVersion(wanted), types*)(seen(_, shift = 2)), "2 m aside")
      assert(differing(asTold, withScene(daylight, new OneVersion(wanted), types*)(seen(_, shift = 0))).size > 400)
    }
  }

  deviceTest("the light on a surface: of all materials, in the middle of a switch too, with a number of the program read at an address") {
    withScope { scope =>
      val own = scope(new VulkanBuffer[OwnLight]("own/light", 1))
      device.uploads.write(own.all)(_ => OwnLight(Radiance(100, 200, 300), 0.5f))
      val bits = own.address.bits
      val flat = new GlslReplacement("lit",
        s"""layout(buffer_reference, std430) readonly buffer OwnLightAt { vec3 nits; float dimming; };
           |struct Lit { vec3 nits; float behind; };
           |Lit lit(Surface s, SurfacePoint at) {
           |  OwnLightAt own = OwnLightAt(uvec2(${bits.toInt}, ${(bits >>> 32).toInt}));
           |  return Lit(own.dimming * own.nits, 0.0);
           |}
           |""".stripMargin)
      for (wanted <- ArraySeq(0.0, 0.5)) withReplaced(dark, new OneVersion(wanted), flat) { scene =>
        row(scene, shift = 0, shareOfSecond = 1)
        val seen = drawn(scene, looking(eye, 320, 80))
        for (i <- 0 until 9) {
          val at = TestCameras.pictured(looking(eye, 320, 80).groups(0).cameras(0), ahead(14, x = 2.2 * i - 7).pose.origin)
          val nits = seen.nits((at.x * 320).toInt, (at.y * 80).toInt)
          assert(Math.abs(nits.r / 50 - 1) < 2e-3 && Math.abs(nits.g / 100 - 1) < 2e-3 && Math.abs(nits.b / 150 - 1) < 2e-3, s"$i: $nits")
        }
      }
    }
  }

  deviceTest("a function of the engine is called by the one in its place: a surface lit as before, but red") {
    val red = new GlslReplacement("lit",
      s"""#define lit engineLit
         |${textOf("lit")}
         |#undef lit
         |Lit lit(Surface s, SurfacePoint at) {
         |  Lit own = engineLit(s, at);
         |  own.nits *= vec3(1.0, 0.0, 0.0);
         |  return own;
         |}
         |""".stripMargin)
    val viewpoint = looking(eye, 320, 80)
    def seen(scene: Scene): HdrTestPixels = {
      row(scene, shift = 0)
      drawn(scene, viewpoint, samples = 1)
    }
    val before = withScene(daylight, new OneVersion(0), types*)(seen)
    val after = withReplaced(daylight, new OneVersion(0), red)(seen)
    val different = differing(before, after)
    assert(different.size > 400)
    for ((x, y) <- different) assert(after.nits(x, y).r == before.nits(x, y).r && after.nits(x, y).g < 1e-3 * after.nits(x, y).r)
  }

  deviceTest("the share of the sun that the air lets through: all of it is the same picture bit for bit as if nobody had asked, none of it is that without a sun") {
    val viewpoint = looking(eye, 320, 80)
    def seen(scene: Scene): HdrTestPixels = {
      row(scene, shift = 0)
      drawn(scene, viewpoint)
    }
    val asked = "    if (i == 0) sent *= sunThrough(push.sky, place);\n"
    assert(textOf("surface_light").contains(asked))
    val before = withScene(daylight, new OneVersion(0), types*)(seen)
    requireEqual(withReplaced(daylight, new OneVersion(0), new GlslReplacement("surface_light", textOf("surface_light").replace(asked, "")))(seen), before, "nobody asks")

    val shut = new GlslReplacement("plain_environment", textOf("plain_environment").replace("return 1.0;", "return 0.0;"))
    val sunless = new PlainEnvironment(daylight.sky, daylight.ground, daylight.sun.copy(illuminance = Illuminance(0, 0, 0)))
    requireEqual(withReplaced(daylight, new OneVersion(0), shut)(seen), withScene(sunless, new OneVersion(0), types*)(seen), "no sun")
    assert(differing(before, withReplaced(daylight, new OneVersion(0), shut)(seen)).size > 400)
  }

  deviceTest("what reflects, the background, the culling and the choice of a version") {
    val viewpoint = looking(eye, 320, 80)
    def seen(scene: Scene): HdrTestPixels = {
      row(scene, shift = 0)
      drawn(scene, viewpoint)
    }
    val lods = new LodByError(pixels = 1)
    val before = withScene(daylight, lods, types*)(seen)

    val noSun = textOf("brdf").replace("  if (cosine <= 0.0) return vec3(0.0);", "  return vec3(0.0);")
    assert(differing(before, withReplaced(daylight, lods, new GlslReplacement("brdf", noSun))(seen)).size > 400)

    val empty = new GlslReplacement("background.frag", "layout(location = 0) out vec4 color;\nvoid main() { color = vec4(0.0, 0.0, 0.0, 1.0); }")
    val withoutSky = withReplaced(daylight, lods, empty)(seen)
    assert(withoutSky.nits(0, 0) == black && before.nits(0, 0).b > 1000)

    val blind = new GlslReplacement("cull_view", "bool mayShow(CullView view, vec3 center, float radius) { return false; }")
    val sky = withScene(daylight, lods, types*)(drawn(_, viewpoint))
    requireEqual(withReplaced(daylight, lods, blind)(seen), sky, "nothing is seen")

    val coarse = new GlslReplacement("lod_by_error", "float version(LodObject object, ErrorBound own) { return 1.0; }")
    requireEqual(withReplaced(daylight, lods, coarse)(seen), withScene(daylight, new OneVersion(1), types*)(seen), "the version 1")
    assert(differing(before, withScene(daylight, new OneVersion(1), types*)(seen)).nonEmpty)
  }

  deviceTest("a mistake is told by the scene, with the file of the program, and nothing is left open") {
    val before = device.lifetimes.live.size
    val message = intercept[IllegalArgumentException] {
      withReplaced(dark, new OneVersion(0), new GlslReplacement("lit", "struct Lit { vec3 nits; float behind; };\n\nLit lit(Surface s) { return Lit(s.color, 0.0); }", "mods/lit.glsl"))(_ => ())
    }.getMessage.nn
    assert(message.startsWith("material type 'standard': mods/lit.glsl: error: there is no `Lit lit(Surface s, SurfacePoint at)`, which `lit` gives\n"), message)
    assert(device.lifetimes.live.size == before)
  }
}
