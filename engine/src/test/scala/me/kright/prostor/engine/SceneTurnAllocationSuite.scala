package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.light.{LightSettings, SunShadows}
import me.kright.prostor.model.Placement
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanValidation}

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Alone in its JVM, by `ofAllocations` of the build: how many objects HotSpot spares depends on what has run before, and here two numbers are compared. See vulkan/DESIGN.md. */
class SceneTurnAllocationSuite extends ProstorAppTests, VulkanAllocationTests {
  cardTest("a warm turn with a car and its wheels that drive in a scene of a thousand others allocates no more than the scene alone does") { card =>
    val car = TestCarFile.write(Path.of("target", "models", "allocations.gltf"))
    Using.resource(new ProstorApp("test", 64, 40, new HeadlessRun(Int.MaxValue), validation = VulkanValidation.Core, card = sameAs(card), cache = null, hasRays = true,
      startWith = _ => AppSettings(light = LightSettings(sun = SunShadows(side = 512))))) { app =>
      import app.given
      // behind the viewer: llvmpipe takes 30 ms a frame to draw them, and what is counted is the same
      val many = FlatArray.from(ArraySeq.tabulate(1000)(i => Placement(Pga3dTranslator.addVector(Pga3dVector(i % 40 - 20, i / 40 - 12, -60)).toMotor)))
      app.load(car, many)
      val driven = app.load(car)
      val poses = ArraySeq.tabulate(100)(i => Pga3dTranslator.addVector(Pga3dVector(i * 0.01, 0, 6)).toMotor)
      val viewpoint = app.look(Pga3dMotor.id)

      def move(i: Int): Unit = {
        app.scene.move(driven.root, poses(i % poses.size))
        driven.turn("wheel_fl", yaw = 0.01 * (i % 7), forwards = i)
      }

      app.scene.skipsCovered = app.settings.skipsCovered
      val ofScene = leastBytes() { i =>
        move(i)
        app.device.queue.run("test/frame") { list =>
          app.lights.update()
          val seen = app.scene.select(list, viewpoint)
          val light = app.lights.draw(list, seen, app.shadows)
          app.scene.opaque(list, app.scene.prepass(list, seen, app.picture), light)
        }.await()
      }
      // both make the views of one display, whose vectors HotSpot spares or not; the app has one lambda more
      val most = ofScene + 127
      val ofApp = leastBytes(enough = most) { i =>
        app.device.queue.flush().await()
        app.nextFrame()
        move(i)
        app.draw(viewpoint)(_ => ())
      }
      info(s"bytes a frame: $ofApp, of the scene alone $ofScene")
      assert(ofApp <= most && ofScene < 2048)
    }
  }
}
