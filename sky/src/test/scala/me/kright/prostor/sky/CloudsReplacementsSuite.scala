package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.TestCameras
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.sky.TestSky.towards
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanDevice, VulkanGlslSuite}

import scala.collection.immutable.ArraySeq

class CloudsReplacementsSuite extends VulkanGlslSuite {
  private val directions = for (elevation <- ArraySeq(-10, 10, 50); azimuth <- 0 until 360 by 45) yield towards(azimuth, elevation)

  private def textOf(name: String): String = (CloudGlsl.sky +: CloudGlsl.shaders).flatMap(_.pieces).find(_.name == name).get.text

  private val places = ArraySeq.tabulate(24)(i => Pga3dPoint(1000.0 * i, 0, 0))

  /** from the ground, and from among the clouds; and what is left of the sun on the ground */
  private def radiance(sky: TestSky): ArraySeq[Pga3dVector] =
    sky.radiance(directions, height = 1700) ++ sky.radiance(directions) ++ sky.radiance(directions, roughness = 1) ++ sky.illuminance(directions) ++ sky.through(places).map(Pga3dVector(_, 0, 0))

  private def radiance(replacements: GlslReplacement*)(using VulkanDevice): ArraySeq[Pga3dVector] = {
    val compiler = new ReplacingCompiler(glsl, replacements.to(ArraySeq))
    withScope { scope =>
      val sky = scope(new TestSky(compiler, Clouds(0.6)))
      val seen = radiance(sky)
      assert(compiler.unused.isEmpty)
      seen
    }
  }

  deviceTest("each pass, and the numbers of the look, change the picture; a copy of the engine's text does not") {
    assume(!device.physical.driver.startsWith("llvmpipe"), "a dozen skies from the start take it over a minute, and a text is put in place of another alike everywhere")
    val before = radiance()
    val passes = CloudGlsl.shaders.map(_.name)
    val copies = passes ++ ArraySeq("cloud_look", "cloud_shape", "cloud_march", "cloud_air", "cloud_around", "cloudy_sky")
    assert(radiance(copies.map(name => new GlslReplacement(name, textOf(name)))*) == before)
    for (name <- passes) {
      val darker = "#define imageStore(image, texel, value) imageStore(image, texel, 0.5 * (value))\n"
      assert(radiance(new GlslReplacement(name, darker + textOf(name))) != before, name)
    }
    assert(radiance(new GlslReplacement("cloud_look", textOf("cloud_look").replace("cloudDense = 0.05", "cloudDense = 0.02"))) != before)
  }

  deviceTest("clouds that are drawn take another look, as those that were made with it") {
    val thin = new GlslReplacement("cloud_look", textOf("cloud_look").replace("cloudDense = 0.05", "cloudDense = 0.002"))
    val compiler = new ReplacingCompiler(glsl, ArraySeq.empty)
    withScope { scope =>
      val sky = scope(new TestSky(compiler, Clouds(0.6)))
      val before = radiance(sky)
      scope(compiler.change(ArraySeq(thin))).take()
      assert(radiance(sky) == radiance(thin))
      scope(compiler.change(ArraySeq.empty)).take()
      assert(radiance(sky) == before)
    }
  }

  deviceTest("what a list that was given up has not computed is computed by the next one") {
    withScope { scope =>
      val sky = scope(new TestSky(glsl, Clouds(0.6)))
      intercept[ArithmeticException](device.queue.run("broken") { list =>
        sky.cloudy.write(list, TestCameras.at(Pga3dPoint(0, 0, 0)))
        throw new ArithmeticException
      })
      assert(radiance(sky) == radiance())
    }
  }
}
