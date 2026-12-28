package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.*
import me.kright.prostor.examples.street.Vienna
import me.kright.prostor.examples.town.Town
import me.kright.prostor.view.{DisplayArea, Displays}
import me.kright.prostor.model.Placement
import me.kright.prostor.sky.Clouds
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** the roadster in the evening, seen from its seat: mirrors, lamps, shadows, versions of meshes, things that move */
class SceneShotOfDriftSuite extends ExampleTests {
  private inline val frames = 10

  /** @param between called after each frame but the last
   *  @return the pictures of these */
  private def driven(card: VulkanPhysicalDevice, clouds: Clouds)(between: (ProstorApp, Long) => Unit): ArraySeq[Array[Byte]] = {
    val shown = ArraySeq.newBuilder[Array[Byte]]
    var driving: Option[ProstorApp] = None
    val run = new HeadlessRun(frames, script = (number, _) => {
      for (app <- driving if number > 1) {
        shown += shownBy(app).bytes
        between(app, number - 1)
      }
    })
    val smoke = new Smoke(Vienna.sky(hour = 20.5, clouds))
    Using.resource(exampleApp(card, run, smoke, Town.types)) { app =>
      driving = Some(app)
      playDrift(app, smoke, Roadster.file().nn, start = DriftView.seat)
    }
    shown.result()
  }

  private def shoot(app: ProstorApp, number: Long): Unit = if (number % 2 == 0) {
    val car = app.scene.ballOf(app.scene.node("roadster.glb")).nn
    val eye = car.center + Pga3dVector(8, 3, if (number % 4 == 0) 10 else -10)
    val viewpoint = Displays.single(0.8, 1.5).viewpoint(Placement.looking(eye, car.center).pose, ArraySeq(DisplayArea(0, 0, 240, 160)))
    Using.resource(new SceneShot(app, viewpoint, 240, 160, app.exposure))(_.await()): Unit
  }

  private def greatestDifference(some: ArraySeq[Array[Byte]], others: ArraySeq[Array[Byte]]): Int =
    some.zip(others).map((a, b) => a.indices.map(i => Math.abs((a(i) & 0xff) - (b(i) & 0xff))).max).max

  // clouds compute a part of their next picture in each list, so one list more brings it a sixtieth of a second sooner
  for ((clouds, most) <- Seq(Clouds.none -> 0, Clouds(cover = 0.4) -> 1)) {
    cardTest(s"pictures of the scene from other places change no byte of the frames by more than $most, with a cover of clouds of ${clouds.cover}") { card =>
      val alone = driven(card, clouds)((_, _) => ())
      assert(!alone.head.sameElements(alone.last))
      assert(greatestDifference(alone, driven(card, clouds)(shoot)) <= most)
    }
  }
}
