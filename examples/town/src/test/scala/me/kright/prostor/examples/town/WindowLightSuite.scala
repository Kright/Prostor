package me.kright.prostor.examples.town

import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.model.Placement
import me.kright.prostor.sky.{EarthSky, SkyClock}

import scala.collection.immutable.ArraySeq
import scala.util.Using

class WindowLightSuite extends ExampleTests {
  /** nits of the places of the picture, all of them of houses, after so many frames */
  private def seen(app: ProstorApp, lights: TownLights, hour: Double, frames: Int): ArraySeq[Double] = {
    for (_ <- 0 until frames) {
      app.nextFrame()
      lights.show(hour)
      app.draw(app.look(Placement.at(-3, 6, 60, Math.toRadians(70), pitch = 0.1).pose))
    }
    for (x <- ArraySeq.range(4, 480, 5); y <- 20 until 200 by 5) yield app.pixel(x, y).radiance.r
  }

  cardTest("the windows that are lit stay lit from frame to frame, and late at night fewer of the same ones are") { card =>
    val sky = new EarthSky(new SkyClock(latitude = 0.841, dayOfYear = 172, solarHour = 0.5, pace = 0))
    Using.resource(exampleApp(card, new HeadlessRun(Int.MaxValue), sky, Town.types)) { app =>
      val lights = Town.build(app)
      app.nextFrame()
      app.draw(app.look(Placement.id.pose))

      def lit(nits: ArraySeq[Double]): Set[Int] = nits.indices.filter(i => nits(i) > 1.5).toSet

      val evening = lit(seen(app, lights, hour = 21, frames = 30))
      val sameEvening = lit(seen(app, lights, hour = 21, frames = 20))
      val night = lit(seen(app, lights, hour = 2, frames = 30))
      assert(evening.size > 60 && sameEvening == evening, s"${evening.size} ${sameEvening.size}")
      assert(night.size < 0.6 * evening.size && night.diff(evening).isEmpty, s"${night.size} of ${evening.size}, others ${night.diff(evening).size}")
    }
  }
}
