package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{HdrPicture, HdrTestPixels}
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuArray

import scala.collection.immutable.ArraySeq

class RayReadmeSuite extends SceneSuite, VulkanRays {
  deviceTest("a ball that is marked mirrors what stands beside it") {
    withScope { scope =>
      val viewpoint = looking(Pga3dPoint(0, 0, 0), width = 200, height = 200)
      val frames = scope(new VulkanFrames())
      withPicture(viewpoint) { picture =>
        val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new LodByError(pixels = 1), reflections = RayReflections))
        val rays = scope(new SceneRays(glsl, scene))
        scene.add(scene.load(Model(TestShapes.sphere(rings = 32), RayMaterial(Material("paint", roughness = 0.1)))), at(0, 0, 5))
        scene.add(scene.load(Model(TestShapes.sphere(rings = 32), glowing("lamp"))), at(3, 0, 1))
        scene.prepare(picture.colorOverDepth.targets)

        def drawn(count: Int): HdrTestPixels = {
          rays.settings = RaySettings(perPixel = count)
          for (_ <- 0 until 8) {
            frames.await()
            frames.frame { list =>
              val seen = scene.select(list, viewpoint)
              rays.follow(list, seen)
              scene.mirrors.draw(list, seen, picture)()
              val draws = scene.prepass(list, seen, picture)
              scene.opaque(list, draws)
              scene.blended(list, draws)
              picture.resolve(list)
            }
          }
          HdrTestPixels.of(picture)
        }
        assert(differing(drawn(1), drawn(0)).nonEmpty)
      }
    }
  }

  deviceTest("whiskers of rays feel what is around, by a compute shader of a program") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new LodByError(pixels = 1)))
      val ball = scene.load(Model(TestShapes.sphere(rings = 32), Material("ball")))
      scene.add(ball, at(5, 1, 0))
      scene.add(ball, at(-9, 1, 0))
      val viewpoint = looking(Pga3dPoint(0, 1, 0), width = 64, height = 40)
      val program = scope(computeProgram("#extension GL_EXT_ray_query : require\n" + pushing[WhiskersPush](
        """float angle = float(i) * 6.2831853 / 64.0;
          |  rayQueryEXT query;
          |  rayQueryInitializeEXT(query, accelerationStructureEXT(push.through), gl_RayFlagsOpaqueEXT, 0xff, push.eye, 0.0, vec3(cos(angle), 0.0, sin(angle)), 100.0);
          |  while (rayQueryProceedEXT(query)) {}
          |  bool isMet = rayQueryGetIntersectionTypeEXT(query, true) != gl_RayQueryCommittedIntersectionNoneEXT;
          |  push.met.at[i] = isMet ? rayQueryGetIntersectionTEXT(query, true) : -1.0;""".stripMargin)))
      val met = scope(new VulkanBuffer[Float]("test/met", 64))
      val readback = scope(new VulkanReadback("test/met", met.all.bytes))
      val frames = scope(new VulkanFrames())

      val rays = scope(new SceneRays(glsl, scene))
      for (_ <- 0 until 8) {
        frames.await()
        frames.frame { list =>
          val seen = scene.select(list, viewpoint)
          val through = rays.follow(list, seen)
          if (through.bits != 0) list.writes(met).compute("whiskers") { compute =>
            compute.bind(program)
            compute.push(WhiskersPush(met.output, through, eye = viewpoint.position - viewpoint.origin))
            compute.dispatch(1, 1, 1)
          }
        }
      }
      device.queue.run("test/read")(_.read(met.all, readback))
      val found = GpuArray[Float](readback.await())
      val metres = ArraySeq.tabulate(64)(found(_))
      assert(Math.abs(metres(0) - 4) < 0.02 && Math.abs(metres(32) - 8) < 0.02 && metres(16) == -1 && metres(48) == -1)
    }
  }
}
