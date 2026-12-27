package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.{Material, Model, SolidMesh}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig}
import me.kright.prostor.view.SeenPixel

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

class PickAppSuite extends ProstorAppTests {
  private def at(place: Pga3dVector): Pga3dMotor = Pga3dTranslator.addVector(place).toMotor

  private def turn(app: ProstorApp, rig: MonitorRig | Null = null): Unit = {
    assert(app.nextFrame())
    app.draw(if (rig == null) app.look(Pga3dMotor.id) else app.look(Pga3dMotor.id, rig))
  }

  cardTest("nothing is under the mouse before the first picture, without a scene, and beside the picture") { card =>
    Using.resource(headlessApp(card)) { app =>
      turn(app)
      assert(app.pick(80, 45).isEmpty)
    }
    Using.resource(headlessApp(card, frames = 100_000)) { app =>
      val ball = app.build("ball")(Model(SolidMesh.sphere("ball", radius = 3), Material("paint")))
      app.scene.move(ball.root, at(Pga3dVector(0, 0, 6)))
      assert(app.pick(80, 45).isEmpty)
      turn(app)
      assert(app.pick(80.9, 45.9).map(_.node.root) == ArraySeq(ball.root))
      assert(ArraySeq((-0.1, 45.0), (160.0, 45.0), (80.0, -0.1), (80.0, 90.0)).forall((x, y) => app.pick(x, y).isEmpty))
      assert(app.pick(80, 45, without = ArraySeq(ball.root)).isEmpty)

      val aimed = app.beginPick(80, 45)
      while (aimed.ready == null) turn(app)
      assert(aimed.ready.nn == app.pick(80, 45))
      aimed.close()
    }
  }

  cardTest("a frame that `draws` leaves out answers for what stands now and where the eye is now, and has no pixels; the next that is drawn is that of a run that draws all") { card =>
    def pictureOf(run: HeadlessRun)(before: ProstorApp => Unit): SeenPixel = Using.resource(headlessApp(card, run = run)) { app =>
      val ball = app.build("ball")(Model(SolidMesh.sphere("ball", radius = 3), Material("paint")))
      app.scene.move(ball.root, at(Pga3dVector(0, 0, 6)))
      turn(app)
      app.scene.move(ball.root, at(Pga3dVector(100, 0, 6)))
      assert(app.nextFrame())
      app.draw(app.look(at(Pga3dVector(100, 0, 0))))
      before(app)
      turn(app)
      app.scene.move(ball.root, at(Pga3dVector(1, 0, 8)))
      turn(app)
      app.pixel(80, 45)
    }

    val left = pictureOf(new HeadlessRun(10, draws = _ == 4)) { app =>
      assert(!app.isDrawing && app.pick(80, 45).map(_.node.name) == Seq("ball") && app.explain(app.scene.node("ball")).isSeen)
      for (ask <- Seq[() => Any](() => app.pixel(80, 45), () => app.savePng(Path.of("target", "none.png")))) {
        assert(intercept[IllegalStateException](ask()).getMessage.nn.contains("frame 2 has no picture"))
      }
    }
    assert(left == pictureOf(new HeadlessRun(10))(app => assert(app.isDrawing)))
  }

  cardTest("on three displays with frames between them, a border and a picture of another scale it answers for the pixel of `pixel`") { card =>
    val rig = MonitorRig(MonitorCount.Three, width = 0.6, distance = 0.6, leftTurn = 0.8, rightTurn = 0.8, frame = 0.03)
    Using.resource(headlessApp(card, frames = 10, width = 480, height = 90, start = AppSettings(samples = 1, border = 16, scale = 0.5))) { app =>
      val room = app.build("room")(Model(SolidMesh.sphere("room", radius = 9), Material("paint", doubleSided = true)))
      val ball = app.build("ball")(Model(SolidMesh.sphere("ball", radius = 0.5), Material("paint")))
      app.scene.move(ball.root, at(Pga3dVector(0, 0, 4)))
      turn(app, rig)
      for (x <- 0 until app.width by 7; y <- 0 until app.height by 6) {
        val seen = app.pixel(x, y).place.nn
        val hits = app.pick(x, y)
        assert(hits.exists(hit => hit.pixels == 0 && (hit.place - seen).norm < 1e-3), s"$x, $y: $seen, $hits")
      }
      val mark = app.onDisplay(app.look(Pga3dMotor.id, rig), Pga3dPoint(0, 0, 4)).nn
      val x = (mark.display + mark.x) * app.width / 3
      assert(app.pick(x, mark.y * app.height).map(_.node.root) == ArraySeq(ball.root, room.root))
    }
  }
}
