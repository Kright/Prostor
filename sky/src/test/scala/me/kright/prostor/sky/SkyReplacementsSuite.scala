package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.{GlslPiece, GlslReplacement, ReplacingCompiler}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanGlslSuite}

import scala.collection.immutable.ArraySeq

class SkyReplacementsSuite extends VulkanGlslSuite {
  private val directions = ArraySeq(Pga3dVector(0, 1, 0), Pga3dVector(0.8, 0.6, 0), Pga3dVector(0, 0.6, -0.8), Pga3dVector(0.6, -0.8, 0))

  private def textOf(name: String): String = (SkyGlsl.sky +: SkyGlsl.shaders).flatMap(_.pieces).find(_.name == name).get.text

  private def radiance(replacements: GlslReplacement*)(using VulkanDevice): ArraySeq[Pga3dVector] = {
    val compiler = new ReplacingCompiler(glsl, replacements.to(ArraySeq))
    withScope { scope =>
      val sky = scope(new TestSky(compiler))
      val seen = sky.radiance(directions)
      assert(compiler.unused.isEmpty)
      seen
    }
  }

  deviceTest("each pass that fills a table, and what several of them stand on, changes the sky; a copy of the engine's text does not") {
    val before = radiance()
    for (name <- ArraySeq("transmittance.comp", "scattered.comp", "ground_light.comp", "seen.comp", "air", "march", "sky")) {
      assert(radiance(new GlslReplacement(name, textOf(name))) == before, name)
    }

    val darker = "#define imageStore(image, texel, value) imageStore(image, texel, 0.5 * (value))\n"
    for (name <- ArraySeq("transmittance.comp", "scattered.comp", "ground_light.comp", "seen.comp")) {
      assert(radiance(new GlslReplacement(name, darker + textOf(name))) != before, name)
    }
    for (name <- ArraySeq("air", "march")) {
      assert(radiance(new GlslReplacement(name, textOf(name).replace("exp(", "0.9 * exp("))) != before, name)
    }
  }

  deviceTest("a sky of a program's own over the tables of the engine") {
    val green = "\nvec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) { return vec3(0.0, direction.y, 0.0); }\n"
    val own = new GlslReplacement("sky", s"#define skyRadiance engineRadiance\n${textOf("sky")}\n#undef skyRadiance$green")
    for ((seen, direction) <- radiance(own).zip(directions)) assert(Math.abs(seen.y - direction.y) < 1e-6 && seen.x == 0 && seen.z == 0)
  }

  deviceTest("a sky that is at work takes other texts: its tables are computed again, as by one made with them") {
    val darker = new GlslReplacement("transmittance.comp", s"#define imageStore(image, texel, value) imageStore(image, texel, 0.5 * (value))\n${textOf("transmittance.comp")}")
    val compiler = new ReplacingCompiler(glsl, ArraySeq.empty)
    withScope { scope =>
      val sky = scope(new TestSky(compiler))
      val before = sky.radiance(directions)
      scope(compiler.change(ArraySeq(darker))).take()
      assert(sky.radiance(directions) == radiance(darker))
      scope(compiler.change(ArraySeq.empty)).take()
      assert(sky.radiance(directions) == before)
    }
  }
}
