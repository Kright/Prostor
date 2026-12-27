package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.light.{Beam, Lamp}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.{Material, Model, Placement, SolidMesh}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** programs that ask what is seen of their scenes */
class ExplainAppSuite extends ProstorAppTests {
  private lazy val carFile = TestCarFile.write(Path.of("target", "models", "explained.gltf"))
  private val ahead = at(0, -0.75, 6)

  private def at(x: Double, y: Double, z: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(x, y, z)).toMotor

  private def turn(app: ProstorApp): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))
  }

  cardTest("a run without a window tells of nodes by their paths, and counts the scene in its report") { card =>
    val told = ArrayBuffer[String]()
    val run = new HeadlessRun(frames = 2, explain = ArraySeq("explained.gltf", "car/wheel_fl", "wheel_fr"), report = true, tell = told += _)
    Using.resource(headlessApp(card, run = run)) { app =>
      app.scene.move(app.load(carFile).root, ahead)
      while (app.nextFrame()) app.draw(app.look(Pga3dMotor.id))
    }
    val Seq(car, wheel, missing, _, counts) = told.toSeq: @unchecked
    assert(car.startsWith("explained.gltf stands at 0.00 -0.75 6.00, 2 parts, ") && car.contains("TEST_ignored") && car.contains("display 1: 2 seen\n"), car)
    assert(wheel.contains("explained.gltf/explained.gltf/car/wheel_fl: 'body' of the material 'rubber', 6.50 m from the eye"), wheel)
    assert(missing == "wheel_fr: no node is called 'wheel_fr', there are explained.gltf, explained.gltf/explained.gltf, explained.gltf/explained.gltf/car, "
      + "explained.gltf/explained.gltf/car/body, explained.gltf/explained.gltf/car/wheel_fl")
    assert(counts.startsWith("2 objects in the scene\ndisplay 1: 2 objects drawn: 24 triangles, 1 draw\n"), counts)
  }

  cardTest("a program without a scene has nothing to explain, and before the first frame a question is refused") { card =>
    val told = ArrayBuffer[String]()
    Using.resource(headlessApp(card, run = new HeadlessRun(frames = 1, explain = ArraySeq("car"), report = true, tell = told += _))) { app =>
      assert(app.nextFrame())
      app.draw(app.look(Pga3dMotor.id))
      assert(told.size == 2 && told(0) == "car: the program has drawn no scene")
    }
    Using.resource(headlessApp(card)) { app =>
      val node = app.scene.add(Placement.id)
      assert(intercept[IllegalStateException](app.explain(node)).getMessage.nn.contains("nothing is drawn into this picture yet"))
      assert(intercept[IllegalStateException](app.counts).getMessage.nn.contains("nothing is drawn into this picture yet"))
    }
  }

  cardTest("a model on its way, one that cannot be read, and one that is closed say so") { card =>
    val executor = new HeldExecutor
    Using.resource(headlessApp(card, run = new HeadlessRun(frames = 100, loadsAtOnce = false), executor = executor)) { app =>
      val car = app.load(carFile)
      app.scene.move(car.root, ahead)
      turn(app)
      val early = app.explain(car.root)
      assert(early.isSeen && early.notes == Seq("it is not loaded yet, a placeholder stands in its place") && early.parts(0).mesh == "placeholder")
      executor.runAll()
      turn(app)
      assert(app.explain(car.node("wheel_fl").nn).notes == car.notes)

      val broken = app.load(Path.of("target", "models", "none.glb")).onFailure(_ => ())
      app.scene.move(broken.root, at(-2, 0, 6))
      executor.runAll()
      turn(app)
      val Seq(why) = app.explain(broken.root).notes: @unchecked
      assert(why.startsWith("it cannot be read, a placeholder stands in its place: ") && why.contains("none.glb"), why)

      car.close()
      assert(app.explain(car.root).standing == NodeStanding.Removed)
    }
  }

  cardTest("what covers a thing is named, and told from what it is sunk in; how large it is in metres, and what its lamps give") { card =>
    Using.resource(headlessApp(card)) { app =>
      def box(name: String, x: Double, y: Double, z: Double): SceneNode =
        app.scene.add(app.scene.load(Model(SolidMesh.box(name, -x / 2, 0, -z / 2, x / 2, y, z / 2)(using Arena.ofAuto()), Material(name))), Placement.id)

      val (lawn, wall, bench) = (box("lawn", 40, 0.2, 40), box("wall", 3, 3, 0.2), box("bench", 2, 0.5, 0.5))
      val lamp = app.lights.add(Lamp(Beam.point(0.6)), bench)
      val eye = Pga3dTranslator.addVector(Pga3dVector(0, 2, -6)).toMotor

      def told(): SceneExplanation = {
        assert(app.nextFrame())
        app.draw(app.look(eye))
        app.explain(bench)
      }

      app.scene.move(lawn, at(0, -0.2, 0))
      app.scene.move(wall, at(0, 0, 3))
      app.scene.move(bench, at(0, -1.2, 0))
      val sunk = told()
      assert(!sunk.isSeen && sunk.toString.startsWith("bench stands at 0.00 -1.20 0.00, 1 part, 2.00 x 0.50 x 0.50 m\n"), sunk)
      assert(sunk.notes == Seq("lawn covers it: it is in that or under it, its top is 0.70 m lower", "the lamp at bench gives 0.60 cd: 0.00 lx on what is 3.00 m away, none from 0.77 m on"))

      lamp.lamp = Lamp(Beam.point(600))
      app.scene.move(bench, at(0, 0, 4))
      val behind = told().notes
      assert(behind.head == "wall is before it" && behind.last == "the lamp at bench gives 600 cd: 66.6 lx on what is 3.00 m away, none from 24.5 m on", behind)

      lamp.factor = 0
      app.scene.move(bench, Placement(at(0, 0, 0), scale = 0.014))
      val small = told()
      assert(small.toString.startsWith("bench stands at 0.00 0.00 0.00, 1 part, 0.0280 x 0.0070 x 0.0070 m by the scale 0.0140\n") && small.notes == Seq("the lamp at bench is out"), small)
    }
  }

  cardTest("with frames between monitors and a border: the pixel is that of the app, and what a frame hides is on no screen") { card =>
    val rig = MonitorRig(MonitorCount.Three, width = 0.6, distance = 0.6, leftTurn = 0.8, rightTurn = 0.8, frame = 0.03)
    Using.resource(headlessApp(card, frames = 10, width = 480, height = 90, start = AppSettings(samples = 1, border = 16))) { app =>
      val car = app.load(carFile)
      val body = car.node("body").nn
      app.scene.show(car.node("wheel_fl").nn, isShown = false)
      val eye = Pga3dPoint(0, 0, 0)
      val gap = app.look(Pga3dMotor.id, rig).groups(3).cameras(0)

      /** the middle of the body goes there */
      def told(place: Pga3dPoint): PartExplanation = {
        app.scene.move(car.root, at(place.x, place.y - 0.75, place.z))
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id, rig))
        app.explain(body).parts(0)
      }

      for ((place, display) <- Seq(Pga3dPoint(0.3, 0.2, 12) -> 1, Pga3dPoint(12, 0.2, 4) -> 0, Pga3dPoint(-12, -0.2, 4) -> 2)) {
        val part = told(place)
        assert(part.views.map(_.view).take(3) == Seq("display 1", "display 2", "display 3"))
        assert(part.views(display).verdict == ViewVerdict.Seen, part)
        val pixel = part.views(display).pixel.nn
        val found = app.pixel(pixel.x, pixel.y)
        assert(!found.isBackground && (found.place.nn - place).norm < 1.4, s"$part: ${found.place}")
      }

      val behind = told(eye + gap.towards(0.5, 0.5) * 400)
      assert(behind.views.count(_.verdict.isDrawn) == 1 && behind.views.find(_.verdict == ViewVerdict.OffScreen).get.view == "behind the frame right of display 1", behind)
      app.look(Pga3dMotor.id, rig)
      val counts = app.counts
      assert(counts.displays.map(_.objects) == Seq(0, 0, 0) && counts.strips.map(_.objects) == Seq(1, 0), counts)
      assert(counts.strips.map(_.name) == Seq("behind the frame right of display 1", "behind the frame right of display 2"))
      val wide = app.look(Pga3dMotor.id, rig.copy(frame = 0.1))
      assert(CanvasDisplays.of(app.canvas.images, wide, app.canvas.withoutBorder(wide)).drop(3).map(_.name) ==
        Seq(1, 2).flatMap(i => Seq(s"behind the frame right of display $i", s"behind the frame left of display ${i + 1}")))
    }
  }

  cardTest("the panel counts the scene and answers of a node; pictures are those of a run without it, and closed it asks nothing") { card =>
    def run(asks: Boolean): Seq[Seq[Double]] = {
      Using.resource(new ProstorApp("test", 1280, 720, new HeadlessRun(frames = 12), inspector = asks, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
        def questions: Int = app.device.lifetimes.live.count { case buffer: VulkanReadback => buffer.label.startsWith("scene/question"); case _ => false }

        val car = app.load(carFile)
        val pictures = ArrayBuffer[Seq[Double]]()
        while (app.nextFrame()) {
          app.scene.move(car.root, at(Math.sin(app.time * 5), -0.75, 6))
          if (asks) {
            app.inspecting.nn.showsPanels = app.frameNumber < 9
            if (app.frameNumber == 5) app.inspecting.nn.scene.explain("wheel_fl")
            if (app.frameNumber == 6) app.inspecting.nn.scene.explain("nothing")
            if (app.frameNumber == 7) assert(app.explain(car.root).isSeen && app.counts.displays(0).objects == 2)
            // the panel counts again in the last frame that shows it, and is closed before the answer
            if (app.frameNumber == 8) Thread.sleep(600)
          }
          app.draw(app.look(Pga3dMotor.id))
          val picture = HdrTestPixels.of(app.picture)(using app.device)
          pictures += (for (y <- 0 until 720 by 9; x <- 0 until 1280 by 9) yield picture.texel(x, y, 1))
        }
        assert(questions == 0)
        pictures.flatten.grouped(100).toSeq.map(_.toSeq)
      }
    }
    assert(run(asks = true) == run(asks = false))
  }
}
