package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class OrthographicAppSuite extends ProstorAppTests {
  private val origin = Pga3dPoint(0, 0, 0)

  /** a picture so many metres high */
  private def camera(height: Double, yaw: Double = 0, pitch: Double = -Math.PI / 2, target: Pga3dPoint = origin): OrbitCamera = {
    val camera = new OrbitCamera(OrbitView(target, distance = height / 2 / Math.tan(0.4), yaw, pitch))
    camera.fovY = 0.8
    camera.isOrthographic = true
    camera
  }

  private def turn(app: ProstorApp, camera: OrbitCamera): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(camera))
  }

  private def box(name: String, half: Double, bottom: Double, top: Double, color: LinearColor)(using Arena): Model =
    Model(SolidMesh.box(name, -half, bottom, -half, half, top, half), Material(name, baseColor = color, roughness = 0.9))

  cardTest("plates of 1 mm and more on a lawn are whole from straight above, in a picture 100 m high, 5 km from zero too") { card =>
    for (target <- ArraySeq(origin, Pga3dPoint(5000, 0, -3000))) {
      Using.resource(headlessApp(card, width = 320, height = 200, start = AppSettings(samples = 1))) { app =>
        val heights = ArraySeq(0.001, 0.002, 0.005)
        for ((height, i) <- heights.zipWithIndex) {
          val plate = app.build(s"plate $i")(box(s"plate $i", half = 10, bottom = -0.5, top = height, LinearColor(0.7, 0.02, 0.02)))
          app.scene.move(plate.root, Placement.at(target.x + 30 * (i - 1), 0, target.z).pose)
        }
        app.scene.move(app.build("lawn")(box("lawn", half = 60, bottom = -1, top = 0, LinearColor(0.02, 0.7, 0.02))).root, Placement.at(target.x, 0, target.z).pose)
        turn(app, camera(height = 100, target = target))
        for (i <- heights.indices; x <- -8 to 8 by 2; y <- -8 to 8 by 2) {
          val radiance = app.pixel(160 + 60 * (i - 1) + 2 * x, 100 + 2 * y).radiance
          assert(radiance.r > 5 * radiance.g, s"${heights(i)} m, $x, $y at $target: $radiance")
        }
      }
    }
  }

  cardTest("a thing of a millimetre that the camera has come to is seen by `app.look(camera)`, with perspective and without") { card =>
    for (isOrthographic <- ArraySeq(false, true)) Using.resource(headlessApp(card, width = 320, height = 200)) { app =>
      val bead = app.build("bead")(box("bead", half = 0.0005, bottom = -0.0005, top = 0.0005, LinearColor(0.5, 0.5, 0.5)))
      val near = camera(height = 0.004, pitch = 0)
      near.isOrthographic = isOrthographic
      turn(app, near)
      assert(app.pick(160, 100).map(_.node.root) == ArraySeq(bead.root) && !app.pixel(160, 100).isBackground)
    }
  }

  cardTest("things of one size are as large in the picture near and far, with those behind the eye; `pick` answers for the pixel") { card =>
    Using.resource(headlessApp(card, frames = 100, width = 320, height = 200)) { app =>
      val posts = ArraySeq(-30.0, 0.0, 400.0).zipWithIndex.map { (z, i) =>
        val post = app.build(s"post $i")(box(s"post $i", half = 0.5, bottom = -0.5, top = 0.5, LinearColor(0.5, 0.5, 0.5)))
        app.scene.move(post.root, Placement.at(3 * (i - 1), 0, z).pose)
        post
      }
      turn(app, camera(height = 10, pitch = 0))
      for ((post, i) <- posts.zipWithIndex; middle = 160 - 60 * (i - 1)) {
        for ((x, y, isOn) <- Seq((-8, 0, true), (8, 0, true), (0, -8, true), (0, 8, true), (-12, 0, false), (12, 0, false), (0, -12, false), (0, 12, false))) {
          val hits = app.pick(middle + x, 100 + y).filter(_.pixels == 0)
          assert(hits.map(_.node.root) == (if (isOn) ArraySeq(post.root) else Nil), s"post $i at $x, $y")
          val seen = app.pixel(middle + x, 100 + y).place
          assert((seen != null) == isOn)
          if (isOn) assert((hits(0).place - seen.nn).norm < 0.01)
        }
      }
    }
  }

  cardTest("the switch keeps what is looked at where it is and as large, and the version of each thing by its size") { card =>
    Using.resource(headlessApp(card, frames = 100, width = 320, height = 200)) { app =>
      val ball = app.build("ball")(Model(SolidMesh.sphere("ball", radius = 1), Material("ball")))
      val seen = for (isOrthographic <- ArraySeq(false, true)) yield {
        val camera = this.camera(height = 40, yaw = 0.3, pitch = -0.2)
        camera.isOrthographic = isOrthographic
        for (_ <- 0 until 3) turn(app, camera)
        val explained = app.explain(ball.root).parts.head
        (across = (145 until 175).filter(app.pixel(_, 100).place != null), upwards = (85 until 115).filter(app.pixel(160, _).place != null), distance = explained.distance, pixels = explained.pixels, version = explained.version.toString)
      }
      assert(seen(0).across.size == 10 && seen(0).upwards.size == 10 && seen(0).across == seen(1).across && seen(0).upwards == seen(1).upwards)
      assert(seen(0).version == seen(1).version && Math.abs(seen(0).pixels / seen(1).pixels - 1) < 0.01 && Math.abs(seen(0).distance - seen(1).distance) < 1e-6)
    }
  }
}
