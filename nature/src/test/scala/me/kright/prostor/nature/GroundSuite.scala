package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.*
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

class GroundSuite extends NatureTests {
  import GroundSuite.carpet

  private val hills = Land(Lands.hills(high = 30, seed = 3)).withRoads(Road.dirt(Array(Pga3dPoint(-300, 0, 5), Pga3dPoint(0, 0, 0), Pga3dPoint(300, 0, 40))))
  private val mountains = Land(Lands.island(half = 5000, high = 550, seed = 1), water = 0)

  /** metres between the drawn ground and the function, at places of the picture */
  private def errors(app: ProstorApp, land: Land, count: Int): ArraySeq[Double] = {
    val random = new Random(1)
    val hits = ArraySeq.fill(count)(app.pick(random.nextInt(app.width), random.nextInt(app.height))).filter(_.nonEmpty).map(_.head.place)
    assert(hits.size > count / 2)
    hits.map(place => Math.abs(place.y - land.height(place.x, place.z))).sorted
  }

  cardTest("near the eye the ground is drawn where the land is, within centimetres") { card =>
    withGround(card, hills) { (app, ground) =>
      for ((x, z) <- Seq(0.0 -> 3.0, 60.0 -> 90.0)) {
        val camera = over(hills, x, z, up = 12, pitch = -1.2)
        for (_ <- 0 until 2) turn(app, ground, camera)
        assert(ground.isReady)
        val found = errors(app, hills, count = 200)
        info(f"at $x%.0f, $z%.0f: half within ${100 * found(found.size / 2)}%.1f cm, 99 of 100 within ${100 * found(found.size * 99 / 100)}%.1f, worst ${100 * found.last}%.1f")
        assert(found(found.size * 9 / 10) < 0.02 && found.last < 0.06)
      }
    }
  }

  cardTest("far from the eye it is off by less than a pixel or two") { card =>
    withGround(card, mountains) { (app, ground) =>
      val camera = over(mountains, 0, -2500, up = 40, pitch = -0.05)
      for (_ <- 0 until 2) turn(app, ground, camera)
      val random = new Random(1)
      val angles = ArraySeq.fill(200)(app.pick(random.nextInt(app.width), random.nextInt(app.height))).filter(_.nonEmpty).map(_.head.place)
        .map(place => Math.abs(place.y - mountains.height(place.x, place.z)) / (place - camera.position).norm).sorted
      info(f"radians: half within ${angles(angles.size / 2)}%.5f, 9 of 10 within ${angles(angles.size * 9 / 10)}%.5f, a pixel is ${1.0 / 360}%.5f")
      assert(angles.size > 80 && angles(angles.size * 9 / 10) < 0.006)
    }
  }

  cardTest("there is no crack between patches, whatever their sizes, near, far and from above") { card =>
    withGround(card, mountains) { (app, ground) =>
      val random = new Random(2)
      val found = for (i <- 0 until 16) yield {
        val up = Seq(2.0, 15.0, 80.0, 400.0)(i % 4)
        turn(app, ground, over(mountains, random.between(-2500.0, 2500.0), random.between(-2500.0, 2500.0), up, yaw = random.between(0.0, 6.0), pitch = -1.1))
        holes(app)
      }
      // llvmpipe rounds one sample away inside of a patch: nature/DESIGN.md, 3
      assert(found.sum <= (if (card.driver.startsWith("llvmpipe")) 1 else 0), found)
    }
  }

  cardTest("the picture does not depend on the way the eye has come") { card =>
    val place = over(mountains, 700, -900, up = 20, pitch = -0.2)
    var direct, byWay = Array.empty[Byte]
    withGround(card, mountains) { (app, ground) =>
      for (_ <- 0 until 2) turn(app, ground, place)
      direct = light(app).stored
    }
    withGround(card, mountains) { (app, ground) =>
      for (i <- 20 to 0 by -1) turn(app, ground, over(mountains, 700 - 23.7 * i, -900 + 41.3 * i, up = 20, pitch = -0.2))
      turn(app, ground, place)
      byWay = light(app).stored
    }
    assert(java.util.Arrays.equals(direct, byWay))
  }

  cardTest("while the windows are late the ground gets coarser, without a hole or a leap, and fine again after them") { card =>
    val held = new HeldExecutor
    withGround(card, mountains, atOnce = false, executor = held) { (app, ground) =>
      val (x, z) = (300.0, -1800.0)
      while (!ground.isReady) {
        held.runAll()
        turn(app, ground, over(mountains, x, z, up = 15, pitch = -0.7))
      }
      val fine = ground.windows.reach(0)
      var last = fine
      for (i <- 1 to 100) {
        turn(app, ground, over(mountains, x + 2 * i, z, up = 15, pitch = -0.7))
        assert(holes(app) <= samplesLost(card), s"after ${2 * i} m")
        assert(ground.windows.reach(0) >= last - 2.1, "at 2 m a frame the finest ground draws back by so much")
        last = Math.min(ground.windows.reach(0), last)
      }
      assert(last == 0 && ground.windows.reach(4) > 0 && !ground.isReady)
      for (_ <- 0 until 100) {
        held.runAll()
        turn(app, ground, over(mountains, x + 200, z, up = 15, pitch = -0.7))
        assert(holes(app) <= samplesLost(card))
      }
      assert(ground.isReady && ground.windows.reach(0) > 0.9 * fine)
    }
  }

  cardTest("a material of one's own stands on the drawn ground by heightAt") { card =>
    val land = Land((x, z) => 10 * Math.sin(x / 40) + 6 * Math.cos(z / 25))
    withGround(card, land, types = ArraySeq(carpet)) { (app, ground) =>
      val at = Pga3dPoint(20, land.height(20, 30), 30)
      val model = app.build("carpet", Placement.at(at.x, at.y, at.z)) {
        val material = Material("carpet", slot = MaterialSlot("carpet", Map.empty, Map.empty))
        // it is level till its vertices are moved, and other versions of it would have two triangles
        Model(Node("carpet", parts = ArraySeq(MeshPart(GroundSuite.sheet, material, limits = LodLimits(most = 1)))))
      }.model.nn
      val parameters = model.parameters("carpet", carpet)
      app.scene.change(parameters, CarpetOwn(ground.windows.address))
      for (up <- Seq(5.0, 38.0, 90.0)) {
        for (_ <- 0 until 2) turn(app, ground, new FlyingCamera(Pga3dPoint(22, land.height(22, 32) + up, 32), pitch = -0.5 * Math.PI))
        var both = 0
        for (x <- -60 to 60 by 15; y <- -60 to 60 by 15) {
          val hits = app.pick(app.width / 2 + x, app.height / 2 + y).filter(_.pixels == 0)
          if (hits.size > 1 && hits(0).node.name == "carpet" && hits(1).node.name == "ground") {
            both += 1
            // the ray is not upright, so it meets the two at places that are some way from each other
            val (upper, lower) = (hits(0).place, hits(1).place)
            val between = land.height(upper.x, upper.z) - land.height(lower.x, lower.z)
            assert(Math.abs(upper.y - 1 - lower.y - between) < 0.01, s"$up m up: $upper, $lower")
          }
        }
        assert(both > 2, s"$both places")
      }
    }
  }

  cardTest("a look is changed between two frames, and a ground can be closed before the app") { card =>
    withGround(card, hills) { (app, ground) =>
      val camera = over(hills, 60, 90, up = 5, pitch = -1)
      for (_ <- 0 until 2) turn(app, ground, camera)
      val before = light(app).stored
      ground.look = GroundLook(grass = LinearColor(0, 0, 1), dryGrass = LinearColor(0, 0, 1))
      turn(app, ground, camera)
      assert(!java.util.Arrays.equals(before, light(app).stored))
      ground.close()
      emptyTurn(app)
      emptyTurn(app)
    }
  }

  cardTest("a plain ground is as bright as the usual one, near and far, on turf and on rock, and is another picture") { card =>
    withGround(card, mountains) { (app, ground) =>
      def shown(isPlain: Boolean, camera: FlyingCamera): HdrTestPixels = {
        ground.look = GroundLook(isPlain = isPlain)
        for (_ <- 0 until 2) turn(app, ground, camera)
        light(app)
      }
      def mean(pixels: HdrTestPixels): Double = pixels.all.map((x, y) => pixels.nits(x, y).b).sum / pixels.all.size

      for (camera <- Seq(over(mountains, 700, -900, up = 2, pitch = -1), over(mountains, 205, 300, up = 40, pitch = -0.6), over(mountains, -300, 900, up = 300, pitch = -1.2))) {
        val (usual, plain) = (shown(isPlain = false, camera), shown(isPlain = true, camera))
        info(f"${mean(usual)}%.2f, plain ${mean(plain)}%.2f")
        assert(Math.abs(mean(plain) / mean(usual) - 1) < 0.05 && !java.util.Arrays.equals(usual.stored, plain.stored))
      }
    }
  }

  cardTest("no speck of the turf is black by headlamps that shine along it") { card =>
    withGround(card, Land((_, _) => 0.0, cover = (_, _) => 0)) { (app, ground) =>
      ground.look = GroundLook()
      for (aside <- Seq(-0.6, 0.6)) app.lights.add(Lamp(Beam.cone(candela = 20_000, inner = 0.6, outer = 0.7), LampColor.like(1, 1, 1), reach = 60), Placement.at(aside, 0.6, 0, pitch = -0.03))
      for (_ <- 0 until 3) turn(app, ground, new FlyingCamera(Pga3dPoint(0, 1.5, 2), pitch = -0.45))
      assert(ground.isReady)
      val pixels = light(app)
      val reds = ArraySeq.from(for (y <- 120 until 360; x <- 200 until 440) yield pixels.nits(x, y).r).sorted
      val (dark, middle) = (reds(reds.size / 1000), reds(reds.size / 2))
      info(f"$middle%.2f cd/m2, one of a thousand under $dark%.3f")
      assert(middle > 1 && dark > 0.15 * middle)
    }
  }

  cardTest("a land with a mountain is as high as it is for the maps of the sun, which are drawn the more often the higher all is") { card =>
    val mountain = Land((x, z) => 400 * Math.exp(-((x - 900) * (x - 900) + z * z) / 90_000))
    withGround(card, mountain, types = Grass.types) { (app, ground) =>
      val grass = new Grass(app, ground.windows, new Wind(app))
      Using.resource(app.scene.trackCasters()) { track =>
        while (!(ground.isReady && grass.isReady)) turn(app, ground, over(mountain, 0, 0, up = 2), grass)
        for (_ <- 0 until 20) track.heights.look()
        info(f"${track.heights.span}%.1f m")
        assert(track.heights.span > 250 && track.heights.span < 480)
      }
    }
  }
}


final case class CarpetOwn(view: GpuAddress[GroundView], pad: Pad[8] = Pad()) derives GpuStruct


object GroundSuite {
  /** a metre over the ground */
  val carpet: MaterialType[CarpetOwn] = MaterialType("carpet", "Surface surface(SurfacePoint at, MaterialRow row, CarpetOwn own) { return standardSurface(at, row); }",
    VertexMovement("""
      vec3 moved(VertexPoint at, CarpetOwn own) {
        vec2 p = vec2(at.origin.xz) + at.place.xz;
        return vec3(at.place.x, heightAt(own.view, p) + 1.0 - float(at.origin.y), at.place.z);
      }""", reach = 40), uses = ArraySeq(NatureGlsl.ground))((_, _) => CarpetOwn(GpuAddress(0)))

  /** 4 m wide, in cells of 1/16 m */
  def sheet(using java.lang.foreign.Arena): Mesh = HeightMap.around(half = 4, cell = 1.0 / 16)((_, _) => 0).tiles("sheet", cells = 128).head
}
