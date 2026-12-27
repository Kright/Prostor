package me.kright.prostor.sky

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** the points of a sky alone, or behind walls, in the dark; the equator of J2000 lies as the axes of the world do */
final class TestStars(compiler: ShaderCompiler, clouds: Clouds | Null = null)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val test: TestSky = scope(new TestSky(compiler, clouds))
  val points: StarPoints = scope(new StarPoints(compiler, if (clouds == null) test.sky else test.cloudy, test.sky))
  private val dots = scope(new TestDots(compiler))
  test.sky.heavens = TestStars.night
  test.sky.planet = TestSky.straight

  def show(stars: Star*): Unit = test.sky.stars = FlatArray.from(stars.to(ArraySeq))

  /** @param walls black triangles */
  def draw(viewpoint: Viewpoint, picture: HdrPicture, walls: ArraySeq[Dot] = ArraySeq.empty): Unit = {
    device.queue.run("test/stars") { list =>
      dots.draw(list, picture, picture.cleared, viewpoint, walls :+ Dot(Pga3dPoint(0, 0, 0), radius = 0, Dot.gray(0)))
      points.draw(list, viewpoint, picture)
      picture.resolve(list)
    }
  }

  override def close(): Unit = scope.close()
}


object TestStars {
  val night: Heavens = Heavens(sun = Pga3dVector(0, -1, 0))

  def star(towards: Pga3dVector, lux: Double): Star = Star(towards.normalizedByNorm, Illuminance(lux, lux, lux))

  /** what the air leaves of the green light of a star, for an eye on the ground */
  def leftOf(towards: Pga3dVector): Double = new AirColumn(Planet.earth, height = 0, rise = towards.normalizedByNorm.y).transmittance.g
}
