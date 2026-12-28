package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera

import scala.collection.immutable.ArraySeq

class RoadsSuite extends NatureTests {
  private def trench(isDrawn: Boolean, water: Double = Double.NegativeInfinity): Land = Land((x, _) => -12 * Math.exp(-x * x / 200), water, cover = (_, _) => 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(-150, 0, 0), Pga3dPoint(150, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(-35, 0, 0), Pga3dPoint(35, 0, 0), isDrawn = isDrawn))))

  cardTest("a bridge is seen where the land has it, its piers under it, and goes when it is closed") { card =>
    val land = trench(isDrawn = true)
    withGround(card, land, types = Roads.types) { (app, ground) =>
      val roads = new Roads(app, ground)
      val above = over(land, 0, 0, up = 30, pitch = -0.5 * Math.PI)
      for (_ <- 0 until 4) turn(app, ground, above)
      assert(roads.isReady)
      val deck = app.pixel(320, 180).place.nn
      assert(Math.abs(deck.y - land.floor(deck.x, 100, deck.z)) < 0.05)

      val pier = land.bridges(0).piers(1)
      for (_ <- 0 until 2) turn(app, ground, over(land, pier.foot.x, -14, up = 1.7))
      val side = app.pixel(320, 180).place.nn
      assert(Math.abs(Math.hypot(side.x - pier.foot.x, side.z - pier.foot.z) - pier.radius) < 0.05)

      roads.close()
      for (_ <- 0 until 2) turn(app, ground, above)
      val below = app.pixel(320, 180).place.nn
      assert(Math.abs(below.y - land.height(below.x, below.z)) < 0.05)
    }
  }

  cardTest("a bridge of a program's own is on the land and not drawn") { card =>
    val land = trench(isDrawn = false)
    withGround(card, land, types = Roads.types) { (app, ground) =>
      assert(new Roads(app, ground).isReady)
      for (_ <- 0 until 4) turn(app, ground, over(land, 0, 0, up = 30, pitch = -0.5 * Math.PI))
      assert(app.pixel(320, 180).place.nn.y < -11 && land.floor(0, 1, 0) > -1)
    }
  }

  cardTest("a bridge is seen upside down in the still water under it, with the sky beside it") { card =>
    val land = trench(isDrawn = true, water = -8)
    val camera = new FlyingCamera(Pga3dPoint(0, -5, -40), pitch = -0.1)

    /** blue of the water where the underside is mirrored, and where the sky over the bridge is */
    def seen(mirror: Double): (Double, Double) = {
      var found = (0.0, 0.0)
      withGround(card, land, types = Roads.types ++ Water.types) { (app, ground) =>
        new Roads(app, ground)
        val water = new Water(app, ground.windows, new Wind(app, x = 0), WaterLook(foam = 0, mirror = mirror))
        for (_ <- 0 until 5) {
          assert(app.nextFrame())
          val view = app.look(camera.pose)
          ground.follow(view)
          water.follow(view)
          app.draw(view)
        }
        val pixels = light(app)
        val ways = Seq(-0.8, 6.0).map { height =>
          val at = app.look(camera.pose).onDisplay(Pga3dPoint(1.5, 2 * land.water - height, 0)).nn
          pixels.nits((at.x * app.width).toInt, (at.y * app.height).toInt).b.toDouble
        }
        found = (ways(0), ways(1))
      }
      found
    }

    val (underSky, besideSky) = seen(mirror = 0)
    val (under, beside) = seen(mirror = 1)
    assert(under < 0.6 * underSky && Math.abs(beside / besideSky - 1) < 0.1, s"$under of $underSky under it, $beside of $besideSky beside")
  }
}
