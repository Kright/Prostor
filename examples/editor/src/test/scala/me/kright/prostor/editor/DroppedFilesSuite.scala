package me.kright.prostor.editor

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.scenefile.*
import me.kright.prostor.model.{LinearColor, Placement, SolidShape}
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.net.URI
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** files from the desktop let go over the editor */
class DroppedFilesSuite extends EditorTests {
  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def lookedOf(hand: EditorHand): LookedModel = hand.editor.desk.asInstanceOf[ModelDesk].looked

  private def statusOf(hand: EditorHand): String = hand.editor.status.text

  /** a car of this name in a folder of its own */
  private def file(name: String): Path = Files.copy(carFile(), newFolder().resolve(name))

  /** a slab with a table, 1 m high and 2 m wide, at zero */
  private def yard(): Path = {
    val file = newFolder().resolve("yard.jsonl")
    Layout.empty(file.getParent.nn).withThing(LayoutThing("slab", LayoutShape(SolidShape.Box, Pga3dVector(40, 0.2, 40)), Placement.at(0, -0.2, 0)))
      .withThing(LayoutThing("table", LayoutShape(SolidShape.Box, Pga3dVector(2, 1, 2), LayoutMaterial(LinearColor(0.4, 0.3, 0.2))), Placement.id)).write(file)
    file
  }

  private def inYard(card: VulkanPhysicalDevice)(body: EditorHand => Unit): Unit = editing(card, yard()) { hand =>
    hand.turn(3)
    hand.look(from = Pga3dPoint(0, 8, 14), to = Pga3dPoint(0, 0, 0))
    body(hand)
  }

  private def drop(hand: EditorHand, files: Path*): Unit = {
    hand.dropped = ArraySeq.from(files.map(_.toString))
    hand.turn()
    settle(hand)
  }

  private def settle(hand: EditorHand): Unit = {
    val until = System.nanoTime() + 20_000_000_000L
    while (hand.editor.desk.isBusy || hand.app.loading.isGoingOn) {
      assert(System.nanoTime() < until, "it takes too long")
      hand.turn()
    }
    hand.turn()
  }

  /** those that were not there before, in the order they were dropped */
  private def added(hand: EditorHand): ArraySeq[LayoutThing] = deskOf(hand).chosen.names.map(deskOf(hand).scene.layout.thing(_))

  private def boxOf(hand: EditorHand, thing: LayoutThing): Pga3dAABB = deskOf(hand).sight.boxOf(thing.name)

  private def isAt(point: Pga3dPoint, x: Double, y: Double, z: Double): Boolean = (point - Pga3dPoint(x, y, z)).norm < 0.03

  cardTest("a file from another folder stands under the mouse and is chosen, one step of undo; the scene is saved with the way to it and read again") { card =>
    val car = file("красная машина 2.gltf")
    inYard(card) { hand =>
      val desk = deskOf(hand)
      hand.aim(Pga3dPoint(-5, 0, 3))
      drop(hand, car)
      val thing = added(hand).head
      assert(added(hand).size == 1 && thing.name.startsWith("красная машина 2-") && isAt(thing.at, -5, 0, 3) && !desk.isBusy)
      assert(statusOf(hand).contains("stays where it lies") && statusOf(hand).contains("../"))
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      val saved = Layout.read(desk.scene.file.nn)
      assert(saved.fileOf(saved.model(thing.model.nn)).equals(car.toAbsolutePath))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(desk.scene.layout.things.keySet == Set("slab", "table") && desk.scene.layout.models.isEmpty)
    }
  }

  cardTest("several stand side by side, each on what is below it, in one step; a file that the scene has is no second model") { card =>
    val (car, taxi) = (file("car.gltf"), file("taxi.gltf"))
    inYard(card) { hand =>
      val layout = deskOf(hand).scene.layout
      hand.aim(Pga3dPoint(0, 1, 0.5))
      drop(hand, car, taxi)
      val (first, second) = (added(hand)(0), added(hand)(1))
      assert(isAt(first.at, 0, 1, 0.5) && second.at.y == 0 && second.at.x > 3 && second.at.z == first.at.z, second.at)
      assert(!boxOf(hand, first).intersects(boxOf(hand, second)))

      hand.aim(Pga3dPoint(-6, 0, 4))
      drop(hand, car)
      assert(added(hand).head.model.nn == "car" && deskOf(hand).scene.layout.models.size == 2 && deskOf(hand).scene.layout.things.size == 5)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(deskOf(hand).scene.layout eq layout)
    }
  }

  cardTest("over the sky it stands where Shift+A would put it; on a system that tells of the mouse after the drop, where that comes in") { card =>
    val car = file("car.gltf")
    inYard(card) { hand =>
      hand.look(from = Pga3dPoint(0, 2, 14), to = Pga3dPoint(0, 2, 0))
      hand.x = 300
      hand.y = 20
      hand.turn()
      val place = deskOf(hand).sight.placeAt(hand.editor.camera.viewpoint, hand.x, hand.y, without = ArraySeq.empty)
      drop(hand, car)
      assert(isAt(added(hand).head.at, place.x, place.y, place.z))

      hand.look(from = Pga3dPoint(0, 8, 14), to = Pga3dPoint(0, 0, 0))
      hand.app.input.isMouseInside = false
      hand.dropped = ArraySeq(car.toString)
      hand.turn(2)
      assert(hand.editor.desk.isBusy)
      hand.aim(Pga3dPoint(-6, 0, 4))
      hand.app.input.isMouseInside = true
      settle(hand)
      assert(isAt(added(hand).head.at, -6, 0, 4))
    }
  }

  cardTest("what is no model, or cannot be read, is told of and changes nothing; those beside it are taken") { card =>
    val car = file("car.gltf")
    val folder = newFolder()
    val broken = Files.writeString(folder.resolve("broken.glb"), "glTF")
    inYard(card) { hand =>
      val before = deskOf(hand).scene.layout
      hand.aim(Pga3dPoint(-5, 0, 3))
      for ((path, told) <- Seq("car.blend" -> "export glTF from Blender", "wood.png" -> ".glb and .gltf may be dropped", "other.jsonl" -> "there is no file", "gone.glb" -> "there is no file",
        "" -> "is a folder", "broken.glb" -> "not added")) {
        drop(hand, folder.resolve(path))
        assert(statusOf(hand).contains(told) && (deskOf(hand).scene.layout eq before) && (deskOf(hand).scene.standing.layout eq before))
      }
      drop(hand, broken, car, folder.resolve("a.png"), folder.resolve("b.png"))
      assert(added(hand).size == 1 && deskOf(hand).scene.layout.models.size == 1)
      assert(Seq("added", "not added", "2 files are not taken").forall(statusOf(hand).contains(_)), statusOf(hand))
    }
  }

  cardTest("nothing is taken while a menu is open; Esc gives up what is not read yet") { card =>
    val car = file("car.gltf")
    inYard(card) { hand =>
      val before = deskOf(hand).scene.layout
      hand.press(GLFW_KEY_F3)
      drop(hand, car)
      assert(statusOf(hand).startsWith("not taken") && (deskOf(hand).scene.layout eq before))
      hand.press(GLFW_KEY_ESCAPE)

      hand.app.input.isMouseInside = false
      hand.dropped = ArraySeq(car.toString)
      hand.turn()
      assert(hand.editor.desk.isBusy && statusOf(hand).startsWith("car.gltf will stand here") && !deskOf(hand).hasChanges)
      deskOf(hand).scene.preview(before)
      hand.turn()
      assert(deskOf(hand).scene.standing.layout.things.size == 3)
      hand.press(GLFW_KEY_ESCAPE)
      assert(!hand.editor.desk.isBusy && (deskOf(hand).scene.standing.layout eq before) && !deskOf(hand).hasChanges)
    }
  }

  cardTest("a model that is looked at gives its place to the one that is dropped, which is seen whole; not to several, and not to what is no model") { card =>
    val large = file("large.gltf")
    Files.writeString(large, Files.readString(large).replace("\"name\": \"car\",", "\"name\": \"car\", \"scale\": [9, 9, 9],"))
    editing(card) { hand =>
      hand.turn(5)
      val first = lookedOf(hand).file
      drop(hand, large, first)
      assert(lookedOf(hand).file.equals(first) && statusOf(hand).startsWith("one model"))
      drop(hand, large.resolveSibling("car.blend"))
      assert(lookedOf(hand).file.equals(first) && statusOf(hand).contains("Blender"))

      for ((file, width) <- Seq(large -> 9 * 3.75, first -> 3.75, first -> 3.75)) {
        drop(hand, file)
        val box = lookedOf(hand).box.nn
        assert(lookedOf(hand).file.equals(file.toAbsolutePath) && Math.abs(box.halfSize.x * 2 - width) < 1e-3 && lookedOf(hand).failure == null)
        assert(box.vertices.map(hand.app.onDisplay(hand.editor.camera.viewpoint, _).nn).forall(place => place.x > 0.05 && place.x < 0.95 && place.y > 0.05 && place.y < 0.95))
        assert(hand.app.scene.node("slab").inWorld().pose.origin.x == box.center.x)
      }
    }
  }

  test("a file that no way leads to from the folder of the scene is no model of it") {
    val elsewhere = Path.of(URI.create("jrt:/java.base/car.glb"))
    assert(FileNames.modelOf(Layout.empty(Path.of("/yard")), elsewhere) == null)
    assert(FileNames.modelOf(Layout.empty(Path.of("/yard")), Path.of("/props/car.glb")).nn.file == "../props/car.glb")
  }
}
