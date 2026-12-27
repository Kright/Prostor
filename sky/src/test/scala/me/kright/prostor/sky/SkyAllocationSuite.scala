package me.kright.prostor.sky

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{HdrPicture, TestCameras}
import me.kright.prostor.sky.TestSky.towards
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class SkyAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("a frame under a sky that has not changed allocates nothing once warm") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl))
      sky.sun = towards(180, 30)
      sky.moon = towards(90, 30)
      val ground = TestCameras.at(Pga3dPoint(3, 0, 5))
      val tower = TestCameras.at(Pga3dPoint(3, 100, 5))
      requireQuiet { _ =>
        val ticket = device.queue.run("test/frame") { list =>
          sky.write(list, ground)
          sky.write(list, tower)
          sky.lights
        }
        ticket.await()
      }
    }
  }

  deviceTest("stars and planets allocate once warm the view of the display and nothing for a star") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl))
      val points = scope(new StarPoints(glsl, sky, sky))
      sky.stars = FlatArray.from(ArraySeq.tabulate(100)(i => TestStars.star(towards(i, i % 60), lux = 1e-6)))
      sky.heavens = TestStars.night.copy(planets = ArraySeq(TestStars.star(towards(180, 30), lux = 1e-5)))
      val picture = scope(new HdrPicture("test", 64, 64))
      picture.exposure = 100
      val ground = TestCameras.at(Pga3dPoint(3, 0, 5))
      // a GpuView is 0.7 KB
      requireAtMost(bytes = 800) { _ =>
        val ticket = device.queue.run("test/frame") { list =>
          list.render(picture.cleared)(_ => ())
          points.draw(list, ground, picture)
        }
        ticket.await()
      }
    }
  }

  for ((where, height) <- ArraySeq("under" -> 0.0, "among" -> 1700.0)) deviceTest(s"$where clouds a new picture of them, six frames of work here, allocates the point it is drawn for and nothing more") {
    assume(!device.physical.driver.startsWith("llvmpipe"), "it draws clouds for minutes, and what the JVM allocates is the same")
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl))
      sky.sun = towards(180, 30)
      val clouds = scope(new CloudySky(sky, glsl, CloudsDetail(side = 256, seconds = 0.1)))
      val ground = TestCameras.at(Pga3dPoint(3, height, 5))
      requireAtMost(bytes = 8) { _ =>
        clouds.advance(1.0 / 60)
        val ticket = device.queue.run("test/frame") { list =>
          clouds.write(list, ground)
          clouds.write(list, ground)
        }
        ticket.await()
      }
    }
  }
}
