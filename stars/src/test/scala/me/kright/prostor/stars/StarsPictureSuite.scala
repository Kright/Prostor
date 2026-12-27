package me.kright.prostor.stars

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, HdrPicture, HdrTestPixels, Viewpoint}
import me.kright.prostor.sky.{Heavens, SkyEnvironment, StarPoints}
import me.kright.prostor.vulkan.VulkanGlslSuite
import me.kright.prostor.vulkan.VulkanTestData.withScope

/** The example of `sky/README.md`, "Stars and the moon". */
class StarsPictureSuite extends VulkanGlslSuite {
  deviceTest("in January Sirius is the brightest in the south, and Orion stands to the right of it and higher") {
    withScope { scope =>
      val sky = scope(new SkyEnvironment(glsl))
      sky.heavens = Heavens.over(latitude = 0.84, dayOfYear = 20, solarHour = 22).copy(moon = null)
      val eye = Pga3dPoint(0, 1.7, 0)
      val picture = scope(new HdrPicture("main", width = 640, height = 400))
      val viewpoint = Viewpoint(Camera(eye, Pga3dVector(0, 0.5, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(fovY = 1.0, aspect = 1.6)), picture)
      picture.exposure = 100

      sky.stars = BrightStars.load()
      sky.moonMap = MoonFace.load()
      val points = scope(new StarPoints(glsl, sky, sky))
      // to count the stars by pixels
      points.starsFlow = false
      device.queue.run("test/night") { list =>
        list.render(picture.cleared)(_ => ())
        points.draw(list, viewpoint, picture)
        picture.resolve(list)
      }

      val seen = HdrTestPixels.of(picture)
      val stars = seen.all.map(p => (p.x, p.y, seen.nits(p.x, p.y).g)).filter(_._3 > 0).sortBy(-_._3)
      val (sirius, sinceSirius) = (stars.head, stars.slice(1, 12))
      assert(stars.size > 500)
      assert(sirius._1 > 200 && sirius._1 < 320 && sirius._3 > 2 * sinceSirius.head._3)
      assert(sinceSirius.count(star => star._1 > sirius._1 + 60 && star._1 < sirius._1 + 260 && star._2 < sirius._2) >= 5)
    }
  }
}
