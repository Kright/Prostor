package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.{LinearColor, Placement}
import me.kright.prostor.scenefile.{Layout, LayoutLamp, LayoutThing}
import me.kright.prostor.view.Exposure
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.nio.file.{Files, Path}
import scala.util.Using

/** things of a layout that are lamps by themselves */
class StandingLampsSuite extends ProstorAppTests {
  private val lamp = LayoutLamp(candela = 800, kelvin = 2700, inner = 0.3, outer = 0.7)
  private val place = Placement.at(0.3, 2, 5, yaw = 0.2, pitch = -1.3)
  private val room = Layout.parse(
    """{"layout":1}
      |{"thing":"block","box":[1,0.6,0.5],"at":[0.6,-1,5],"yaw":0.5}
      |{"thing":"floor","box":[20,0.2,20],"at":[0,-1.2,5]}
      |""".stripMargin)
  private val lit = withLamp(lamp)

  private def withLamp(lamp: LayoutLamp, at: Placement = place): Layout = room.withThing(LayoutThing("lamp", lamp, at))

  private def darkApp(card: VulkanPhysicalDevice): ProstorApp = {
    val app = new ProstorApp("test", 160, 90, new HeadlessRun(1000), validation = VulkanValidation.Core, card = sameAs(card), cache = null)
    app.exposure = Exposure.ofEv100(4)
    app
  }

  /** as what has changed is seen from the next list on, and the maps of shadows a turn later at most */
  private def pixels(app: ProstorApp): Array[Byte] = {
    for (_ <- 0 until 3) {
      assert(app.nextFrame())
      app.draw(app.look(Pga3dMotor.id))
    }
    val file = Files.createTempFile("prostor-lamps", ".png")
    app.savePng(file)
    try Files.readAllBytes(file) finally Files.delete(file)
  }

  private def freshPicture(card: VulkanPhysicalDevice, layout: Layout): Array[Byte] = Using.resource(darkApp(card)) { app =>
    app.stand(layout)
    pixels(app)
  }

  cardTest("a lamp of a thing gives the picture of the same lamp of `app.lights`, a cone, one that falls from its axis on, one of a colour, one all around") { card =>
    for ((ofFile, ofLights) <- Seq(
      lamp -> Lamp(Beam.cone(800, inner = 0.3, outer = 0.7), LampColor.ofKelvin(2700)),
      LayoutLamp(candela = 500, outer = 1, reach = 9) -> Lamp(Beam.cone(500, inner = 0, outer = 1), LampColor.ofKelvin(6500), reach = 9),
      LayoutLamp(candela = 300, color = LinearColor(0.5, 0, 0.25)) -> Lamp(Beam.point(300), LampColor.like(1, 0, 0.5)))) {
      val own = Using.resource(darkApp(card)) { app =>
        app.stand(room)
        app.lights.add(ofLights, withLamp(ofFile).thing("lamp").place)
        pixels(app)
      }
      val ofThing = freshPicture(card, withLamp(ofFile))
      assert(ofThing.sameElements(own) && !ofThing.sameElements(freshPicture(card, room)), ofFile)
    }
  }

  cardTest("show(next) gives the picture of a fresh stand, whatever is changed, and back; the lamp stays the same one while its numbers change") { card =>
    val others = Vector(
      withLamp(lamp.copy(inner = 0)), withLamp(lamp.copy(inner = 0.69)), withLamp(lamp.opened(0.4)), withLamp(lamp.copy(candela = 200)), withLamp(lamp.copy(kelvin = 6000)),
      withLamp(lamp.copy(kelvin = null, color = LinearColor(0, 1, 0))), withLamp(lamp.copy(reach = 4)), withLamp(LayoutLamp(candela = 800, kelvin = 2700)), withLamp(lamp, Placement.at(-0.5, 1.5, 5, pitch = -1.5)))
    val ofStart = freshPicture(card, lit)
    Using.resource(darkApp(card)) { app =>
      val yard = app.stand(lit)
      assert(pixels(app).sameElements(ofStart))
      val placed = yard.lamp("lamp").nn
      for (next <- others) {
        val fresh = freshPicture(card, next)
        assert(!fresh.sameElements(ofStart), next.text)
        yard.show(next)
        assert(pixels(app).sameElements(fresh), next.text)
        assert(yard.lamp("lamp").nn eq placed)
        yard.show(lit)
        assert(pixels(app).sameElements(ofStart), s"${next.text}, and back")
      }
    }
  }

  cardTest("a lamp goes away, comes, becomes a box and a place and a lamp again, is out while its node is hidden, and what the program has dimmed stays so when its line changes") { card =>
    val (ofRoom, ofLamp) = (freshPicture(card, room), freshPicture(card, lit))
    val asBox = room.withLines("""{"thing":"lamp","box":[0.2,0.2,0.2],"at":[0.3,1,5]}""")
    val asPlace = room.withThing(lit.thing("lamp").copy(lamp = null))
    val ofBox = freshPicture(card, asBox)
    Using.resource(darkApp(card)) { app =>
      val yard = app.stand(room)
      for ((next, picture) <- Seq(lit -> ofLamp, room -> ofRoom, lit -> ofLamp, asBox -> ofBox, lit -> ofLamp, asPlace -> ofRoom, lit -> ofLamp)) {
        yard.show(next)
        assert(pixels(app).sameElements(picture), next.text)
      }
      app.scene.show(yard.node("lamp"), false)
      assert(pixels(app).sameElements(ofRoom))
      app.scene.show(yard.node("lamp"))
      yard.lamp("lamp").nn.factor = 0
      yard.show(withLamp(lamp.copy(candela = 1000)))
      assert(pixels(app).sameElements(ofRoom) && yard.lamp("block") == null)
      assert(app.explain(yard.node("lamp")).notes.exists(_.contains("is out")))
      yard.lamp("lamp").nn.factor = 1
      val note = app.explain(yard.node("lamp")).notes.mkString
      assert(note.contains("the lamp at lamp gives 1,000 cd: 111 lx on what is 3.00 m away, none from 31.6 m on, along its +z and to 0.70 radians from there"), note)
      yard.close()
      assert(pixels(app).length > 0 && app.lights.count == 0)
    }
  }

  cardTest("another colour, fall or strength within the same reach draws no map of shadows anew, another angle or reach once") { card =>
    Using.resource(darkApp(card)) { app =>
      app.settings = app.settings.copy(light = app.settings.light.copy(sun = null))
      val two = lit.withThing(LayoutThing("other", LayoutLamp(candela = 400, outer = 0.6), Placement.at(-0.6, 2, 5, pitch = -1.4)))
      val yard = app.stand(two)

      def passes: Int = {
        val history = app.frames.history
        (for (i <- 0 until history.length; record = history(i).record; row <- 0 until record.rowCount if record.labelOf(row) == "lamps/maps/page") yield row).size
      }

      def passesOf(next: Layout): Int = {
        val before = passes
        yard.show(next)
        for (_ <- 0 until 8) {
          app.nextFrame()
          app.draw(app.look(Pga3dMotor.id))
        }
        passes - before
      }

      def changed(lamp: LayoutLamp): Int = passesOf(two.withThing(two.thing("lamp").copy(lamp = lamp)))

      assert(passesOf(two) > 0)
      val near = lamp.copy(reach = 20)
      changed(near)
      for (same <- Seq(near.copy(kelvin = 5000), near.copy(inner = 0.1), near.copy(candela = 100), near.copy(candela = 5000))) assert(changed(same) == 0, same)
      for (other <- Seq(lamp.copy(candela = 1200), lamp.opened(0.9))) assert(changed(other) == 1, other)
    }
  }
}
