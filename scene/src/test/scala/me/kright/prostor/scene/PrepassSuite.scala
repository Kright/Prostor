package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.scene.pipeline.SceneBackground
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class PrepassSuite extends MaterialSuite {
  private val sun = DirectionalLight(Pga3dVector(0.3, 0.9, -0.3).normalizedByNorm, Illuminance(50_000, 50_000, 50_000))
  private val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)

  for (samples <- ArraySeq(1, 4)) {
    deviceTest(s"over a prepass every pixel is, bit for bit, what one pass with a depth of its own draws, $samples samples a pixel, 80 km from zero") {
      withDraws(environment, TestTypes.swinging) { draws =>
        withScope { scope =>
          val random = new Random(11)
          val meshes = ArraySeq(TestShapes.sphere(rings = 24), TestShapes.sphere(color = LinearColor(0.9, 0.5, 0.2), rings = 7),
            MeshShapes.terrain(cells = 60, minX = -1, minZ = -1, side = 2, (x, z) => 0.3 * MeshShapes.noisy(3 * x, 3 * z)))
          val materials = for (slot <- ArraySeq(null, TestTypes.swingingSlot(0.4)); doubleSided <- ArraySeq(false, true)) yield {
            Material(s"$slot $doubleSided", baseColor = LinearColor(0.7, 0.6, 0.4), roughness = 0.4, slot = slot, doubleSided = doubleSided)
          }
          val eye = Pga3dPoint(8e4 + 0.123, 3.7, -5e4)
          val things = ArraySeq.fill(150) {
            val at = eye + Pga3dVector(random.between(-6.0, 6.0), random.between(-4.0, 4.0), random.between(6.0, 30.0))
            draws.thing(meshes(random.nextInt(meshes.size)), materials(random.nextInt(materials.size)),
              Placement(Pga3dTranslator.addVector(at.toVectorUnsafe).geometric(TestCameras.rotor(random)), scale = random.between(0.3, 1.5)))
          }

          val camera = Camera(Pga3dTranslator.addVector(eye.toVectorUnsafe).toMotor, fovY = 0.7, aspect = 1.5)
          val picture = scope(new HdrPicture("test", width = 768, height = 512, samples = samples))
          val formats = picture.colorOverDepth.targets
          draws.prepare(formats)
          val viewpoint = Viewpoint(camera, picture)
          device.queue.run("test/two passes")(draws.draw(_, viewpoint, picture, things))
          val twoPasses = HdrTestPixels.of(picture).save(s"prepass-$samples")

          val behind = scope(new SceneBackground(glsl, environment.glsl))
          device.queue.run("test/one pass") { list =>
            draws.draw(list, picture, picture.cleared, viewpoint, things) { (render, push) =>
              for ((thing, i) <- things.zipWithIndex) {
                val overDepth = draws.pipelines.color(thing.bucket, formats)
                draws.draw(render, overDepth.program.pipeline(VulkanPipelineState(cull = overDepth.state.cull), formats), push, thing, i)
              }
              behind.draw(render, push.views, push.sky)
            }
            picture.resolve(list)
          }
          val onePass = HdrTestPixels.of(picture)
          val different = twoPasses.all.count((x, y) => (0 until 3).exists(channel => twoPasses.texel(x, y, channel) != onePass.texel(x, y, channel)))
          assert(different == 0)
          val empty = background(draws, viewpoint, picture)
          assert(twoPasses.all.count((x, y) => twoPasses.nits(x, y) != empty.nits(x, y)) > 768 * 512 / 3)
        }
      }
    }
  }

  deviceTest("a movement moves the vertices by the parameters of its type, in the depth as in the colour, of what is cut out and blended too") {
    withDraws(dark, TestTypes.swinging) { draws =>
      val sphere = TestShapes.sphere(rings = 16)
      val camera = cameraOf(256, 256)
      for (state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5), MaterialState.Marking(), MaterialState.Blended)) {
        val still = glowing(s"still $state", state)
        val x = 1.0
        for ((material, y) <- ArraySeq(still -> 0.0, still.copy(slot = TestTypes.swingingSlot(0.5)) -> 0.5 * Math.sin(3 * x))) {
          val thing = draws.thing(sphere, material, ahead(12, x)).copy(at = ahead(12, x).copy(scale = 0.25))
          val seen = drawn(draws, camera, 256, 256, samples = 4, thing)
          val lit = seen.all.filter((x, y) => seen.nits(x, y).r > glow / 2)
          val center = TestCameras.pictured(camera, Pga3dPoint(x, y, 12))
          assert(Math.abs(lit.map(_.y + 0.5).sum / lit.size - center.y * 256) < 0.7, s"${material.name}, $y")
        }
      }
    }
  }
}
