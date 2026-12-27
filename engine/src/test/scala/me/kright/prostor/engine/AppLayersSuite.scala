package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.view.*
import me.kright.prostor.importer.ModelImport
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, Scene}
import me.kright.prostor.vulkan.*

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.util.Using

/** From a layer of the API to the one below it, a step at a time: `docs/architecture.md`. */
class AppLayersSuite extends ProstorAppTests {
  private val size = (width = 160, height = 90)

  private def box(using Arena): Model =
    Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 4), Pga3dPoint(1, 1, 6))), Material("lamp", emission = LinearColor(40_000, 9000, 2000)))

  private def picturesOf(card: VulkanPhysicalDevice)(play: ProstorApp => Unit): (shown: Seq[Int], corner: Radiance) =
    Using.resource(headlessApp(card, frames = 100, width = size.width, height = size.height)) { app =>
      play(app)
      val shown = shownBy(app)
      (shown.all.flatMap((x, y) => shown.rgba(x, y)), app.pixel(2, 2).radiance)
    }

  private def playModel(app: ProstorApp): Unit = {
    app.build("box")(box)
    for (_ <- 0 until 2) emptyTurn(app)
  }

  cardTest("the scene is drawn by the program, in the body of draw, with a pass between two of its steps; the picture is the same") { card =>
    val short = picturesOf(card)(playModel)
    val byHand = picturesOf(card) { app =>
      import app.given
      given Arena = Arena.ofAuto()
      val scene = app.scope(new Scene(app.glsl, app.environment, HdrPicture.formats(app.picture.samples), new LodByError(pixels = 1)))
      scene.add(app.scope(scene.load(ModelImport.prepare(box, ForkJoinPool.commonPool))), Placement.id)
      var between = 0
      for (_ <- 0 until 2) {
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id)
        app.draw(viewpoint) { list =>
          val draws = scene.prepass(list, scene.select(list, viewpoint), app.picture)
          list.compute("between")(_ => between += 1)
          scene.opaque(list, draws)
          scene.blended(list, draws)
        }
      }
      assert(between == 2)
    }
    assert(byHand.shown == short.shown && byHand.corner == short.corner)
  }

  cardTest("a tone of the program over the glare of the engine: a halo around a lamp, on two displays; none without the glare") { card =>
    def seen(hasGlare: Boolean): VulkanTestPixels = Using.resource(headlessApp(card, frames = 100, width = 80, height = 90)) { app =>
      import app.given
      app.canvas.tone = app.scope(new GreenTone(app.glsl, hasGlare))
      app.addWindow(80, 90)
      app.build("box")(box)
      for (_ <- 0 until 2) {
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id, Displays.row(2, width = 0.8, height = 0.9, distance = 0.8)))
      }
      shownBy(app, window = 1)
    }

    val (plain, halo) = (seen(hasGlare = false), seen(hasGlare = true))
    val beside = 45
    assert(plain.rgba(2, 45)(1) > 100 && plain.rgba(beside, 45)(0) == 0 && plain.rgba(2, 45)(0) == 0, "only green is shown")
    assert(halo.rgba(beside, 45)(1) > plain.rgba(beside, 45)(1))
  }
}
