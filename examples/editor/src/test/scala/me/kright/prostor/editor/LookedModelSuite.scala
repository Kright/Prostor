package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{Radiance, Viewpoint}
import me.kright.prostor.importer.ModelImport
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import java.awt.Color
import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** `editor/run car.glb`: looked at, exported again, broken and mended */
class LookedModelSuite extends EditorTests {
  private def deskOf(hand: EditorHand): ModelDesk = hand.editor.desk.asInstanceOf[ModelDesk]

  /** of the red body, 0.75 above zero */
  private def body(hand: EditorHand): Radiance = hand.light(hand.app.onDisplay(hand.editor.camera.viewpoint, Pga3dPoint(0, 0.75, 0)).nn)

  /** each frame is drawn: an eye gets used to those */
  private def looking(card: VulkanPhysicalDevice, file: Path = carFile())(body: EditorHand => Unit): Unit = editing(card, file) { hand =>
    hand.watch()
    body(hand)
  }

  private def eyeOf(viewpoint: Viewpoint) = (viewpoint.origin, viewpoint.groups(0).cameras(0).axisForward)

  cardTest("a model stands on a slab under the sun, whole in the picture, and the slab goes under what it stands on") { card =>
    looking(card) { hand =>
      hand.turn(20)
      assert(isRed(body(hand)))
      val layout = hand.app.scene.roots
      assert(layout.map(_.name).toSet == Set("model", "slab"))
      assert(hand.app.scene.node("slab").inWorld().pose.origin.y == -0.2)
      val corners = deskOf(hand).looked.box.nn.vertices.map(hand.app.onDisplay(hand.editor.camera.viewpoint, _).nn)
      assert(corners.forall(place => place.x > 0.05 && place.x < 0.95 && place.y > 0.05 && place.y < 0.95))
    }
  }

  cardTest("the slab is as light and as grey from 7 to 17 h, whatever the shadow of the model") { card =>
    looking(card) { hand =>
      hand.turn(5)
      deskOf(hand).panel.isOpen = false
      for (hour <- Seq(7.0, 8.0, 10.0, 12.0, 16.0, 17.0)) {
        deskOf(hand).light.hour = hour
        hand.turn(3)
        val shown = hand.shown
        // the shadow goes over one of the sides
        val slab = Seq(30, 930).map(x => new Color(shown.getRGB(x, 420))).maxBy(_.getGreen)
        val told = s"at $hour: $slab"
        assert(Math.abs(slab.getRed - slab.getGreen) < 9 && Math.abs(slab.getBlue - slab.getGreen) < 9, told)
        assert(Math.abs(slab.getGreen - 165) < 15, told)
      }
    }
  }

  cardTest("a model of some centimetres has the shadow that one of metres has") { card =>
    /** beside the panel and over the status line */
    def darkPixels(scale: Double): Int = {
      val file = carFile()
      Files.writeString(file, Files.readString(file).replace("\"name\": \"car\",", s"\"name\": \"car\", \"scale\": [$scale, $scale, $scale],"))
      var count = 0
      looking(card, file) { hand =>
        hand.turn(20)
        deskOf(hand).panel.isOpen = false
        hand.turn()
        val shown = hand.shown
        count = (for (x <- 0 until shown.getWidth; y <- 0 until 480) yield new Color(shown.getRGB(x, y))).count(color => color.getRed < 100 && color.getGreen < 100 && color.getBlue < 130)
      }
      count
    }

    val (large, small) = (darkPixels(1), darkPixels(0.02))
    assert(large > 5000 && Math.abs(small - large) < 0.1 * large, s"large $large, small $small")
  }

  cardTest("written again it is read again, and the eye stays; cut short, the model stays and it is told why, once it is whole it is seen by itself") { card =>
    val file = carFile()
    val text = Files.readString(file)
    looking(card, file) { hand =>
      hand.turn(30)
      val (eye, first) = (eyeOf(hand.editor.camera.viewpoint), deskOf(hand).looked.model)
      assert(deskOf(hand).looked.failure == null)

      Files.writeString(file, text.replace("0.8, 0.04, 0.04, 1", "0.0625, 0.5, 0.0625, 1").replace("\"scale\": [1.5, 1.5, 1.5]", "\"scale\": [1.75, 1.5, 1.5]"))
      hand.turn(30)
      val second = deskOf(hand).looked.model
      assert(isGreen(body(hand)) && !(second eq first) && eyeOf(hand.editor.camera.viewpoint) == eye)

      Files.writeString(file, text.take(text.length / 2))
      hand.turn(30)
      val why = String.valueOf(deskOf(hand).looked.failure)
      assert(isGreen(body(hand)) && (deskOf(hand).looked.model eq second) && why.contains("car.gltf") && why.contains("stays"))
      val told = hand.picture

      Files.writeString(file, text)
      hand.turn(30)
      assert(isRed(body(hand)) && deskOf(hand).looked.failure == null && eyeOf(hand.editor.camera.viewpoint) == eye && hand.picture != told)
    }
  }

  cardTest("a file that is not there is told of, and seen when it comes") { card =>
    val file = carFile()
    val text = Files.readString(file)
    Files.delete(file)
    looking(card, file) { hand =>
      hand.turn(5)
      assert(String.valueOf(deskOf(hand).looked.failure).contains("there is no file") && deskOf(hand).looked.model == null)
      Files.writeString(file, text)
      hand.turn(30)
      assert(isRed(body(hand)) && deskOf(hand).looked.failure == null)
    }
  }

  test("what a version is off by is in metres of the model, whatever its nodes make of the mesh") {
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      def ball(scale: Double) = new Model(Node("ball", Placement.at(0, 0, 0, scale = scale), parts = ArraySeq(MeshPart(SolidMesh.sphere("ball", radius = 1, rings = 32), Material("paint")))))
      val (whole, small) = (ModelFacts.of(ModelImport.prepare(ball(1), _.run())), ModelFacts.of(ModelImport.prepare(ball(0.01), _.run())))
      assert(whole.versions.size > 1 && whole.versions.last.error > 0)
      assert(Math.abs(small.versions.last.error * 100 / whole.versions.last.error - 1) < 1e-9)
    }
  }

  cardTest("the facts of a model: size, triangles by versions, materials, notes; the panel is drawn with them and without") { card =>
    looking(card) { hand =>
      hand.turn(2)
      val facts = ModelFacts.of(deskOf(hand).looked.model.nn.model, deskOf(hand).looked.model.nn.notes)
      assert(facts.versions(0) == VersionFacts(triangles = 24, error = 0) && facts.nodeCount == 3 && facts.meshCount == 1, "the wheel and the body are one mesh")
      assert(facts.materials.map(_.material.name) == Seq("paint", "rubber") && facts.materials.forall(material => material.triangles == 12 && material.maps.isEmpty))
      assert(Math.abs(facts.box.halfSize.x * 2 - 3.75) < 1e-6 && facts.box.min.y == 0 && facts.notes.exists(_.contains("TEST_ignored")))
      assert(facts.size.geometry.bytes > 0 && facts.size.imageBytes == 0)

      hand.turn(30)
      val open = hand.picture
      deskOf(hand).panel.isOpen = false
      hand.turn()
      assert(hand.picture != open)
    }
  }
}
