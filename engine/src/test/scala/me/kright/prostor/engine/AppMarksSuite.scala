package me.kright.prostor.engine

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.view.{DirectionalLight, Environment, Illuminance, LineColor, PlainEnvironment, Radiance}
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Lines that an app draws of what it has decided. */
class AppMarksSuite extends ProstorAppTests {
  private val (width, height) = (320, 200)
  private val sun: Environment =
    new PlainEnvironment(Radiance(1, 1, 1), Radiance(1, 1, 1), DirectionalLight(Pga3dVector(0.2, 1, 0.1).normalizedByNorm, Illuminance(20, 20, 20)))

  /** a wall 10 m ahead, a box behind it, a lamp before it */
  private def withApp(card: VulkanPhysicalDevice, inspector: Boolean = false)(body: ProstorApp => Unit): Unit =
    Using.resource(new ProstorApp("test", width, height, new HeadlessRun(1000), environment = sun, inspector = inspector, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      def box(name: String, low: Pga3dPoint, high: Pga3dPoint): LoadedModel =
        app.build(name)(Model(SolidMesh.box(name, Pga3dAABB(low, high)), Material(name, baseColor = LinearColor(0.2, 0.2, 0.2), roughness = 1)))

      box("floor", Pga3dPoint(-30, -2.5, -30), Pga3dPoint(30, -1.5, 30))
      val wall = box("wall", Pga3dPoint(-4, -1.5, 10), Pga3dPoint(4, 3, 10.5))
      box("hidden", Pga3dPoint(-0.5, -0.5, 20), Pga3dPoint(0.5, 0.5, 21))
      app.lights.add(Lamp(Beam.point(100), LampColor.white, reach = 10), Placement.at(1, 1, 6))
      app.lights.addPreciseBox(wall.root, Pga3dAABB(Pga3dPoint(-4, -1, 9), Pga3dPoint(4, 2, 11)))
      app.exposure = 0.05
      body(app)
    }

  private def shown(app: ProstorApp, frames: Int = 8): VulkanTestPixels = {
    for (_ <- 0 until frames) emptyTurn(app)
    shownBy(app)
  }

  private def differing(a: VulkanTestPixels, b: VulkanTestPixels): IndexedSeq[(x: Int, y: Int)] = a.all.filter((x, y) => a.rgba(x, y) != b.rgba(x, y))

  cardTest("each kind of lines is drawn while it is on, over the same picture, and leaves nothing after it") { card =>
    withApp(card) { app =>
      val plain = shown(app, frames = 12)
      val kinds = ArraySeq[(name: String, ask: Boolean => Unit)](
        (name = "sun", ask = app.marks.sun = _), (name = "lamps", ask = app.marks.lamps = _), (name = "boxes", ask = app.marks.boxes = _), (name = "covered", ask = app.marks.covered = _))
      for (kind <- kinds) {
        kind.ask(true)
        val lined = shown(app)
        val count = differing(plain, lined).size
        val isPossible = kind.name != "covered" || app.scene.canSkipCovered(app.picture)
        assert((count > 50) == isPossible && count < width * height / 5, s"${kind.name}: $count pixels")
        kind.ask(false)
        assert(differing(plain, shown(app, frames = 1)).isEmpty, kind.name)
      }
    }
  }

  cardTest("a ball is around what the wall hides, and there is none when all is drawn") { card =>
    withApp(card) { app =>
      val plain = shown(app)
      if (!app.scene.canSkipCovered(app.picture)) cancel(s"$card draws all with ${app.picture.samples} samples")
      app.marks.covered = true
      val around = differing(plain, shown(app))
      assert(around.nonEmpty && around.forall((x, y) => Math.hypot(x + 0.5 - width / 2, y + 0.5 - height / 2) < 14), around)
      app.settings = app.settings.copy(skipsCovered = false)
      val _ = shown(app)
      assert(differing(plain, shown(app)).isEmpty)
    }
  }

  cardTest("the lines of a program and those of the marks do not stand in each other's way, and the panel offers them") { card =>
    withApp(card, inspector = true) { app =>
      app.marks.boxes = true
      val marked = shown(app, frames = 12)
      app.lines.add(Pga3dPoint(-1, 0, 5), Pga3dPoint(1, 0, 5), LineColor.red)
      assert(differing(marked, shown(app, frames = 1)).size > 50)
      assert(differing(marked, shown(app, frames = 1)).isEmpty)
      app.inspecting.nn.show(AppPanel.Scene)
      app.marks.sun = true
      app.marks.lamps = true
      val _ = shown(app)
    }
  }
}
