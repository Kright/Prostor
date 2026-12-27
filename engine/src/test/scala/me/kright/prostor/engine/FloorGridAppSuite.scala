package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.prostor.view.{Camera, DirectionalLight, Displays, Environment, Illuminance, PlainEnvironment, Radiance, Viewpoint}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.tone.Screen
import me.kright.prostor.scene.SceneView
import me.kright.prostor.vulkan.*

import java.nio.file.Files
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** lines at each metre of the floor, over what the windows show */
class FloorGridAppSuite extends ProstorAppTests {
  private val (width, height) = (480, 300)
  private val down = Pga3dVector(0, -1, 0)
  private val sun: Environment =
    new PlainEnvironment(Radiance(1, 1, 1), Radiance(1, 1, 1), DirectionalLight(Pga3dVector(0.2, 1, 0.1).normalizedByNorm, Illuminance(20, 20, 20)))
  /** 10 m above a corner between lines */
  private val fromAbove = Camera(Pga3dPoint(0.5, 10, 0.5), down, up = Pga3dVector(0, 0, -1), Pga3dViewWindow.symmetric(0.6, width.toDouble / height))
  private val low = Camera(Pga3dPoint(0.3, 1.5, -8), Pga3dVector(0.2, -0.1, 1), up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.8, width.toDouble / height))

  private def withApp(card: VulkanPhysicalDevice, start: AppSettings = AppSettings())(body: ProstorApp => Unit): Unit =
    Using.resource(new ProstorApp("test", width, height, new HeadlessRun(1000), environment = sun, startWith = _ => start, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      app.exposure = 0.05
      body(app)
    }

  private def box(app: ProstorApp, name: String, low: Pga3dPoint, high: Pga3dPoint): LoadedModel =
    app.build(name)(Model(SolidMesh.box(name, Pga3dAABB(low, high)), Material(name, baseColor = LinearColor(0.2, 0.2, 0.2), roughness = 1)))

  /** @param afar without perspective, what is so many metres ahead stays as large; 0 for with it */
  private def shown(app: ProstorApp, camera: Camera, hasGrid: Boolean = true, afar: Double = 0): VulkanTestPixels = {
    app.floorGrid.isShown = hasGrid
    for (_ <- 0 until 2) {
      assert(app.nextFrame())
      val viewpoint = Viewpoint(camera, app.picture)
      app.draw(if (afar > 0) viewpoint.fromAfar(afar) else viewpoint)
    }
    shownBy(app)
  }

  private def inFile(app: ProstorApp): IndexedSeq[Int] = {
    val file = Files.createTempFile("prostor-grid", ".png")
    try {
      app.savePng(file)
      val image = ImageIO.read(file.toFile).nn
      for (y <- 0 until height; x <- 0 until width) yield image.getRGB(x, y) & 0xffffff
    } finally Files.delete(file)
  }

  private def ofShown(pixels: VulkanTestPixels): IndexedSeq[Int] = for (y <- 0 until height; x <- 0 until width) yield {
    val rgba = pixels.rgba(x, y)
    rgba(0) << 16 | rgba(1) << 8 | rgba(2)
  }

  /** how much brighter or darker, of 255 */
  private def difference(a: VulkanTestPixels, b: VulkanTestPixels, x: Int, y: Int): Int = (0 until 3).map(i => Math.abs(a.rgba(x, y)(i) - b.rgba(x, y)(i))).max

  private def pixelOf(camera: Camera, point: Pga3dPoint): (x: Int, y: Int) = {
    val place = camera.placeOf(point).get
    (x = Math.floor(place.x * width).toInt, y = Math.floor(place.y * height).toInt)
  }

  cardTest("what the window shows has it while it is on, and pictures of it only when they are asked to") { card =>
    withApp(card) { app =>
      val _ = box(app, "wall", Pga3dPoint(-1, 0, 2), Pga3dPoint(1, 1, 2.2))
      val plain = shown(app, low, hasGrid = false)
      val grid = shown(app, low)
      assert(plain.all.count((x, y) => difference(plain, grid, x, y) > 5) > 1000)
      assert(inFile(app) == ofShown(plain))
      app.floorGrid.isInPictures = true
      assert(inFile(app) == ofShown(grid))
      app.floorGrid.isShown = false
      assert(ofShown(shown(app, low, hasGrid = false)) == ofShown(plain))
    }
  }

  cardTest("while the panels of the next frame are being made, as by F12, a picture has neither them nor the grid") { card =>
    Using.resource(headlessApp(card, frames = 10, width = width, height = height, panels = true)) { app =>
      def turn(hasPanel: Boolean): Unit = {
        assert(app.nextFrame())
        if (hasPanel) ImGui.button("Start")
        app.draw(app.look(Placement.at(0, 1.5, 0).pose))
      }

      turn(hasPanel = false)
      val plain = ofShown(shownBy(app))
      app.floorGrid.isShown = true
      turn(hasPanel = true)
      assert(inFile(app) != plain && inFile(app) != ofShown(shownBy(app)))
      assert(app.nextFrame())
      ImGui.button("Start")
      assert(inFile(app) == plain)
      app.draw(app.look(Placement.at(0, 1.5, 0).pose))
    }
  }

  cardTest("its lines are at whole metres, the axes in their colours, without perspective too") { card =>
    withApp(card) { app =>
      for (afar <- ArraySeq(0.0, 10.0)) {
        val (plain, grid) = (shown(app, fromAbove, hasGrid = false, afar), shown(app, fromAbove, afar = afar))

        def change(x: Double, z: Double): Int = {
          val at = pixelOf(fromAbove, Pga3dPoint(x, 0, z))
          difference(plain, grid, at.x, at.y)
        }

        for (x <- -3 to 4; z <- -2 to 3) {
          assert(change(x + 0.5, z + 0.5) == 0)
          assert(change(x, z + 0.5) > 20 && change(x + 0.5, z) > 20, s"$x $z")
        }
        val ofAxisX = pixelOf(fromAbove, Pga3dPoint(1.5, 0, 0))
        val ofAxisZ = pixelOf(fromAbove, Pga3dPoint(0, 0, 1.5))
        val (red, blue) = (grid.rgba(ofAxisX.x, ofAxisX.y), grid.rgba(ofAxisZ.x, ofAxisZ.y))
        assert(red(0) > red(2) + 80 && blue(2) > blue(0) + 80)
      }
    }
  }

  cardTest("a path 3 cm high hides it from above and aslant, and a model of 4 mm does by an eye that is near") { card =>
    withApp(card) { app =>
      def hidden(size: Double, distance: Double): Unit = {
        val name = s"slab $size"
        val slab = box(app, name, Pga3dPoint(-1.5 * size, 0, -1.5 * size), Pga3dPoint(1.5 * size, 0.03 * size, 1.5 * size))
        for (way <- ArraySeq(down, Pga3dVector(0.3, -1, -1).normalizedByNorm)) {
          val camera = Camera(Pga3dPoint(0, 0, 0) - way * distance, way, up = Pga3dVector(0, 0, -1), Pga3dViewWindow.symmetric(0.6, width.toDouble / height), near = 0.01 * size)
          for (afar <- ArraySeq(0.0, distance)) {
            val (plain, grid) = (shown(app, camera, hasGrid = false, afar), shown(app, camera, afar = afar))
            val onSlab = for (x <- -5 to 5; z <- -5 to 5) yield {
              val at = pixelOf(camera, Pga3dPoint(0.2 * x * size, 0.03 * size, 0.2 * z * size))
              difference(plain, grid, at.x, at.y)
            }
            assert(onSlab.max <= 2, (size, way, afar))
          }
        }
        app.scene.move(slab.root, Placement.at(0, -10, 0))
      }

      hidden(1, distance = 8)
      hidden(0.13, distance = 0.65)
    }
  }

  cardTest("what stands on the floor hides it, and what lies in it does not, wherever the last bits of its top are") { card =>
    withApp(card) { app =>
      val _ = box(app, "box", Pga3dPoint(-2.7, 0, -1.7), Pga3dPoint(-0.3, 1, 1.7))
      val lawn = box(app, "lawn", Pga3dPoint(0.2, -0.5, -2.4), Pga3dPoint(3.7, 0, 2.4))
      for (afar <- ArraySeq(0.0, 10.0)) {
        val seen = for (top <- ArraySeq(0.0, 1e-7, -1e-7, 1e-4, -1e-4, 3e-3)) yield {
          app.scene.move(lawn.root, Placement.at(0, top, 0))
          val (plain, grid) = (shown(app, fromAbove, hasGrid = false, afar), shown(app, fromAbove, afar = afar))

          def change(x: Double, z: Double): Int = {
            val at = pixelOf(fromAbove, Pga3dPoint(x, 0, z))
            difference(plain, grid, at.x, at.y)
          }

          assert(change(-1.5, 1) == 0 && change(-1, 0.5) == 0)
          ArraySeq((1.5, 1.0), (2.0, 1.5), (2.5, -1.0), (3.0, 0.5)).map(change)
        }
        assert(seen.flatten.min > 20)
        for (other <- seen; (a, b) <- seen(0).zip(other)) assert(Math.abs(a - b) <= 3, seen)
      }
    }
  }

  cardTest("seen from its edge without perspective the floor is a line, and has none below it") { card =>
    withApp(card) { app =>
      val front = Camera(Pga3dPoint(0.3, 1, 10), Pga3dVector(0, 0, -1), up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.6, width.toDouble / height))
      val (plain, grid) = (shown(app, front, hasGrid = false, afar = 10), shown(app, front, afar = 10))
      val ofFloor = pixelOf(front, Pga3dPoint(0.3, 0, 0)).y
      val changed = (0 until height).filter(y => (0 until width).exists(x => difference(plain, grid, x, y) > 5))
      assert(changed.forall(y => Math.abs(y - ofFloor) <= 2), (ofFloor, changed))
    }
  }

  cardTest("near the horizon there is nothing of the metres, and a step of a millimetre changes no pixel by much") { card =>
    withApp(card) { app =>
      val plain = shown(app, low, hasGrid = false)
      val grid = shown(app, low)
      val horizon = pixelOf(low, low.eye + Pga3dVector(0.2, 0, 1) * 1e7).y
      val counts = (horizon - 20 until height).map(y => (0 until width).count(x => difference(plain, grid, x, y) > 5))
      assert(counts.take(20).sum == 0 && counts.drop(20).take(4).max < width / 10 && counts.last > 20, counts)
      val moved = shown(app, low.copy(eye = low.eye + Pga3dVector(0.001, 0, 0.001)))
      assert(moved.all.map((x, y) => difference(grid, moved, x, y)).max < 40)
    }
  }

  cardTest("by night and at noon it is seen alike") { card =>
    withApp(card) { app =>
      val _ = box(app, "floor", Pga3dPoint(-30, -1, -30), Pga3dPoint(30, 0, 30))
      for (exposure <- ArraySeq(0.0001, 0.005, 0.05)) {
        app.exposure = exposure
        val (plain, grid) = (shown(app, fromAbove, hasGrid = false), shown(app, fromAbove))
        for (x <- -3 to 4; z <- -2 to 3; (atX, atZ) <- ArraySeq((x + 0.5, z.toDouble), (x.toDouble, z + 0.5))) {
          val at = pixelOf(fromAbove, Pga3dPoint(atX, 0, atZ))
          assert(difference(plain, grid, at.x, at.y) > 20, s"$exposure: $atX $atZ")
        }
      }
    }
  }

  cardTest("a floor at another height, from below, from within, and under a view of the scene, which has none") { card =>
    withApp(card) { app =>
      app.floorGrid.height = 2
      val below = fromAbove.copy(eye = Pga3dPoint(0.5, -8, 0.5), forward = Pga3dVector(0, 1, 0))
      val (plain, grid) = (shown(app, below, hasGrid = false), shown(app, below))
      val at = pixelOf(below, Pga3dPoint(2, 2, 1.5))
      assert(difference(plain, grid, at.x, at.y) > 20)
      val within = low.copy(eye = Pga3dPoint(0, 2, 0))
      assert(ofShown(shown(app, within)) == ofShown(shown(app, within, hasGrid = false)))
      val _ = box(app, "box", Pga3dPoint(-1, 0, 0), Pga3dPoint(1, 1, 1))
      app.view = SceneView.Normals
      assert(ofShown(shown(app, low)) == ofShown(shown(app, low, hasGrid = false)))
    }
  }

  cardTest("on two displays, at half the pixels, with a border and on an HDR screen it is where it is on one") { card =>
    val displays = Displays.row(2, width = 1, height = 1.25, distance = 1)
    val pose = Placement.at(0.3, 1.5, -8, pitch = 0.2).pose

    def changed(start: AppSettings, screen: Screen): Set[(x: Int, y: Int)] = {
      var found = Set.empty[(x: Int, y: Int)]
      withApp(card, start) { app =>
        setScreen(app, screen)
        val pictures = for (hasGrid <- ArraySeq(false, true)) yield {
          app.floorGrid.isShown = hasGrid
          for (_ <- 0 until 2) {
            assert(app.nextFrame())
            app.draw(app.look(pose, displays))
          }
          shownBy(app)
        }
        found = pictures(0).all.filter((x, y) => pictures(0).rgba(x, y) != pictures(1).rgba(x, y)).toSet
      }
      found
    }

    val usual = changed(AppSettings(), Screen.neutral)
    assert(usual.size > 1000)
    for ((start, screen) <- ArraySeq((AppSettings(scale = 0.5), Screen.neutral), (AppSettings(border = 32), Screen.neutral), (AppSettings(samples = 1), Screen(VulkanSignal.Hdr10, white = 200, peak = 1000)))) {
      val other = changed(start, screen)
      val (missing, more) = ((usual diff other).size, (other diff usual).size)
      assert(missing < usual.size / 20 && more < usual.size / 5, s"$start $screen: of ${usual.size} $missing are missing, and $more more")
    }
  }
}
