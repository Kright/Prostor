package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{DirectionalLight, DisplayArea, Displays, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.model.{LinearColor, Material, Model, Placement, SolidMesh}
import me.kright.prostor.scene.SceneView
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.lang.foreign.ValueLayout
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** a floor, and a plate 3 m over it that shades it at noon, 40 m aside of what the window shows */
class SceneShotSuite extends ProstorAppTests {
  private val noon = new PlainEnvironment(Radiance(500, 500, 500), Radiance(500, 500, 500), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(20000, 20000, 20000)))
  private val (width, height) = (160, 90)

  private def withFloor(card: VulkanPhysicalDevice)(body: (ProstorApp, () => Unit) => Unit): Unit = {
    Using.resource(new ProstorApp("test", width, height, new HeadlessRun(Int.MaxValue), environment = noon, validation = VulkanValidation.Core, card = sameAs(card), cache = Path.of("target", "shot"))) { app =>
      val white = Material("white", baseColor = LinearColor(0.8, 0.8, 0.8), roughness = 1)
      app.build("floor")(Model(SolidMesh.box("floor", -60, -1, -60, 60, 0, 60), white))
      app.scene.move(app.build("plate")(Model(SolidMesh.box("plate", -1, 0, -1, 1, 0.1, 1), white)).root, Placement.at(40, 3, 0))
      app.scene.move(app.build("box")(Model(SolidMesh.box("box", -0.5, 0, -0.5, 0.5, 1, 0.5), white)).root, Placement.at(0, 0, 6))
      val camera = new FlyingCamera(Pga3dPoint(0, 2, 0))
      camera.lookAt(Pga3dPoint(0, 0, 8))
      body(app, () => {
        assert(app.nextFrame())
        app.draw(app.look(camera.pose))
      })
    }
  }

  private def bytesOf(app: ProstorApp, from: Pga3dPoint, to: Pga3dPoint, view: SceneView | Null = null): Array[Byte] = {
    val viewpoint = Displays.single(0.8, width.toDouble / height).viewpoint(Placement.looking(from, to).pose, ArraySeq(DisplayArea(0, 0, width, height)))
    Using.resource(new SceneShot(app, viewpoint, width, height, app.exposure, view))(_.await().toArray(ValueLayout.JAVA_BYTE))
  }

  private def greenAt(bytes: Array[Byte], x: Int, y: Int): Int = bytes(4 * (y * width + x) + 1) & 0xff

  cardTest("from the eye of the window it is the picture of the window, byte by byte") { card =>
    withFloor(card) { (app, turn) =>
      for (_ <- 0 until 3) turn()
      val shot = Using.resource(new SceneShot(app, app.shownEyes, width, height, app.exposure))(_.await().toArray(ValueLayout.JAVA_BYTE))
      assert(shot.sameElements(shownBy(app).bytes))
    }
  }

  cardTest("far from the window it has light and shadows of its own; the frames after it are those of a run without it") { card =>
    withFloor(card) { (app, turn) =>
      for (_ <- 0 until 2) turn()
      // aslant from beside, for the plate would hide its shadow from above
      val shot = bytesOf(app, Pga3dPoint(40, 2, -8), Pga3dPoint(40, 0, 0))
      val (shade, light) = (greenAt(shot, 80, 45), greenAt(shot, 10, 45))
      assert(light > 100 && shade < 0.6 * light, s"$shade in the shadow, $light beside it")
      for (_ <- 0 until 2) turn()
      val after = shownBy(app).bytes
      withFloor(card) { (alone, turn) =>
        for (_ <- 0 until 4) turn()
        assert(after.sameElements(shownBy(alone).bytes))
      }
    }
  }

  cardTest("a view paints it with numbers and not the window; two views are two pictures") { card =>
    withFloor(card) { (app, turn) =>
      turn()
      app.prepareViews()
      while (!app.scene.views.isReady) {
        turn()
        Thread.sleep(20)
      }
      val before = shownBy(app).bytes
      val (from, to) = (Pga3dPoint(40, 8, -8), Pga3dPoint(40, 1.5, 0))
      val layers = bytesOf(app, from, to, SceneView.Layers)
      val normals = bytesOf(app, from, to, SceneView.Normals)
      assert(!layers.sameElements(normals) && !layers.sameElements(bytesOf(app, from, to)))
      assert(app.view == null)
      turn()
      assert(shownBy(app).bytes.sameElements(before))
    }
  }
}
