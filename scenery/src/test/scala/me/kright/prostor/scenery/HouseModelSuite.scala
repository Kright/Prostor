package me.kright.prostor.scenery

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppSettings, ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.model.{LinearColor, Placement}
import me.kright.prostor.region.*
import me.kright.prostor.scene.SceneParameters
import me.kright.prostor.scenery.houses.{HouseMaterial, HouseShown}
import me.kright.prostor.view.{DirectionalLight, HdrTestPixels, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.vulkan.VulkanFormat

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class HouseModelSuite extends ExampleTests {
  private val house = Building.of(GroundShape.rectangle(1000, 2000, 1014, 2009), levels = 2, roof = RoofShape.Gabled, roofHeight = 3)

  test("a house is counted from its foot, wherever its corners are, and its walls go down as far as they are asked to") {
    Using.resource(Arena.ofShared().nn) { arena =>
      given Arena = arena
      val box = HouseModel.of(house, below = 3).box
      assert(Math.abs(box.min.y + 3) < 0.01 && Math.abs(box.max.y - house.height) < 1.5)
      assert(Math.abs(box.min.x + box.max.x) < 1 && Math.abs(box.min.z + box.max.z) < 1 && box.max.x > 6.9 && box.max.x < 8)
    }
  }

  test("a plain look has the colour that was asked for on every wall") {
    val look = HouseLook.plain(LinearColor(1, 0, 0))
    assert(look.wall == look.roofColor && look.style == HouseStyle.Blank && !look.isSight)
  }

  cardTest("a house that a program has built is lit by the lamps it made for it") { card =>
    Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(100_000, loadsAtOnce = true), types = HouseLayer.types, card = sameAs(card), cache = null)) { app =>
      val lamps = new HouseLamps(app)
      val built = app.build("house", Placement.at(5, 1, 5))(HouseModel.of(house))
      lamps.light(built)
      def shown: Option[HouseShown] = Option(built.model).flatMap(_.materials.headOption).map(_.parameters.asInstanceOf[SceneParameters[HouseShown]].value)
      val until = System.nanoTime + 60_000_000_000L
      while (!shown.exists(_.isShining == 1) && System.nanoTime < until) {
        assert(app.nextFrame())
        val view = app.look(Placement.looking(Pga3dPoint(0, 5, 40), Pga3dPoint(0, 3, 0)).pose)
        lamps.follow(view, app.dt, hour = 22)
        app.draw(view)
      }
      assert(shown.map(_.light) == Some(lamps.address))
    }
  }

  cardTest("a house that is turned has the same walls, windows and roof, when it is looked at from the same side") { card =>
    val evenLight = new PlainEnvironment(Radiance(300, 300, 300), Radiance(300, 300, 300), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(1, 1, 1)))
    Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(Int.MaxValue, loadsAtOnce = true), environment = evenLight, types = HouseLayer.types, card = sameAs(card), executor = _.run(), cache = null,
      startWith = _ => AppSettings(color = VulkanFormat.Rgba16Float))) { app =>
      import app.given
      app.exposure = 1
      def seen(yaw: Double): ArraySeq[Double] = {
        val stand = Placement.at(0, 0, 0, yaw)
        val built = app.build(s"house $yaw", stand)(HouseModel.of(house))
        for (_ <- 0 until 4) {
          assert(app.nextFrame())
          app.draw(app.look((stand * Placement.looking(Pga3dPoint(-9, 11, 17), Pga3dPoint(0, 4, 0))).pose))
        }
        built.close()
        val pixels = HdrTestPixels.of(app.picture)
        ArraySeq.tabulate(160 * 90)(i => pixels.nits(i % 160, i / 160).g)
      }
      val (straight, turned) = (seen(0), seen(2.2))
      val other = straight.lazyZip(turned).count((a, b) => Math.abs(a - b) > 0.2 * (a + b)).toDouble / straight.length
      assert(other < 0.01 && straight.distinct.length > 100, s"$other of the pixels differ")
    }
  }
}
