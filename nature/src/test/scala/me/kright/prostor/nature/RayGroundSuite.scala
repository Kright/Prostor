package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.model.*
import me.kright.prostor.raytracing.{RayMaterial, RaySettings}
import me.kright.prostor.scene.ViewKind
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** a wall that mirrors all, at z = 0, before an eye that looks down at it, so nothing but ground is in it */
class RayGroundSuite extends NatureTests, VulkanRays {
  private val seen = GroundLook(isSeenByRays = true)
  private val hills = Lands.hills(high = 20, seed = 3)
  private val meadow = Land(hills, cover = (_, _) => 0)
  private val fromWall = 8.0
  private val sun = DirectionalLight(Pga3dVector(0.3, 0.8, -0.4).normalizedByNorm, Illuminance(60_000, 60_000, 60_000))
  private val sky = Radiance(2000, 2500, 4000)

  private def withWall(card: VulkanPhysicalDevice, land: Land, look: GroundLook, hasRays: Boolean = true)(body: (ProstorApp, Ground) => Unit): Unit =
    Using.resource(new ProstorApp("test", 640, 360, new HeadlessRun(Int.MaxValue), environment = new PlainEnvironment(sky, sky, sun), types = Ground.types, startWith = _.nearest(AppSettings(border = 0)),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null, hasRays = hasRays)) { app =>
      val high = land.height(0, 0)
      val silver = RayMaterial(Material("silver", baseColor = LinearColor.white, metallic = 1, roughness = 0.02, doubleSided = true))
      val wall = app.build("wall")(Model(SolidMesh.box("wall", -30, high - 5, 0, 30, high + 20, 0.1), silver))
      app.scene.seenIn(wall.root, ViewKind.Display)
      body(app, new Ground(app, land, look))
    }

  private def eye(land: Land, isBehind: Boolean = false): Pga3dMotor = {
    val side = if (isBehind) 1 else -1
    val camera = new FlyingCamera(Pga3dPoint(0, land.height(0, 0) + 2.5, side * fromWall))
    camera.lookAt(Pga3dPoint(0, land.height(0, 0) + 0.6, 0))
    camera.pose
  }

  /** @param stand of whom the ground follows */
  private def draw(app: ProstorApp, ground: Ground, eye: Pga3dMotor, stand: Pga3dMotor | Null = null, frames: Int = 1): HdrTestPixels = {
    for (_ <- 0 until frames) {
      assert(app.nextFrame())
      val view = app.look(eye)
      ground.follow(if (stand == null) view else app.look(stand))
      app.draw(app.look(eye))
    }
    light(app)
  }

  /** over what is in the lower middle of a picture */
  private def mean(pixels: HdrTestPixels): Radiance = {
    val places = pixels.all.filter((x, y) => x > 200 && x < 440 && y > 130 && y < 195)
    val all = places.map((x, y) => pixels.nits(x, y))
    Radiance(all.map(_.r).sum / all.size, all.map(_.g).sum / all.size, all.map(_.b).sum / all.size)
  }

  private def told(light: Radiance): String = f"${light.r}%.0f ${light.g}%.0f ${light.b}%.0f"

  cardTest("a wall mirrors the ground before it in the colours it is drawn in") { card =>
    withWall(card, meadow, seen) { (app, ground) =>
      import app.given
      val mirrored = draw(app, ground, eye(meadow), frames = 12).save("ray-ground-mirrored")
      assert(ground.isReady)
      // what is in the wall: the same place from behind it, where the wall is not
      app.scene.show(app.scene.node("wall"), isShown = false)
      val drawn = draw(app, ground, eye(meadow, isBehind = true), frames = 4).save("ray-ground-drawn")
      val (a, b) = (mean(mirrored), mean(drawn))
      info(s"mirrored ${told(a)}, drawn ${told(b)} cd/m²")
      for ((x, y) <- Seq(a.r -> b.r, a.g -> b.g, a.b -> b.b)) assert(Math.abs(x / y - 1) < 0.15)
    }
  }

  cardTest("under crowns the mirrored ground is as much darker as the drawn one") { card =>
    val shares = for (cover <- Seq(0.0, 0.9)) yield {
      val land = Land(hills, cover = (_, _) => cover)
      // no colour but one, so the share of the sky alone is told, and no sun
      val grey = LinearColor(0.2, 0.2, 0.2)
      var found = (0.0, 0.0)
      withWall(card, land, GroundLook(grass = grey, dryGrass = grey, litter = grey, heath = grey, isSeenByRays = true)) { (app, ground) =>
        val mirrored = mean(draw(app, ground, eye(land), frames = 12))
        app.scene.show(app.scene.node("wall"), isShown = false)
        found = (mirrored.b, mean(draw(app, ground, eye(land, isBehind = true), frames = 4)).b)
      }
      found
    }
    info(shares.map((mirrored, drawn) => f"mirrored $mirrored%.0f, drawn $drawn%.0f").mkString("open ", "; under crowns ", ""))
    assert(shares(1)._1 < 0.8 * shares(0)._1)
    assert(Math.abs(shares(1)._1 / shares(0)._1 - shares(1)._2 / shares(0)._2) < 0.1)
  }

  cardTest("what is mirrored stands still while the meshes go on with the eye") { card =>
    withWall(card, meadow, seen) { (app, ground) =>
      import app.given
      val first = draw(app, ground, eye(meadow), frames = 12)
      var was = first
      val leaps = for (i <- 1 to 12) yield {
        val stand = eye(meadow).origin + Pga3dVector(0.7 * i, 0, -1.1 * i)
        val now = draw(app, ground, eye(meadow), stand = new FlyingCamera(stand).pose)
        val apart = now.all.filter((x, y) => x > 200 && x < 440 && y > 130 && y < 195).map((x, y) => Math.abs(now.nits(x, y).g / was.nits(x, y).g - 1))
        was = now
        (apart.sum / apart.size, apart.max)
      }
      info(leaps.map((mean, most) => f"$mean%.4f/$most%.3f").mkString(", "))
      assert(leaps.forall((mean, _) => mean < 0.02))
    }
  }

  cardTest("switched off between two frames it leaves nothing, and the picture is that of a ground that never had it") { card =>
    withWall(card, meadow, GroundLook()) { (app, ground) =>
      val never = draw(app, ground, eye(meadow), frames = 12)
      val before = app.scene.objectsTaken
      ground.look = seen
      val on = draw(app, ground, eye(meadow), frames = 4)
      assert(app.scene.objectsTaken == before + 5 && !java.util.Arrays.equals(on.stored, never.stored))
      assert(app.device.lifetimes.live.exists(_.label == "ground/ray colors"))
      ground.look = GroundLook()
      val off = draw(app, ground, eye(meadow), frames = 6)
      assert(app.scene.objectsTaken == before && !app.device.lifetimes.live.exists(_.label == "ground/ray colors"))
      assert(java.util.Arrays.equals(off.stored, never.stored))
    }
  }

  cardTest("without rays, in the app or by its settings, asking for it changes nothing") { card =>
    def objects(hasRays: Boolean, perPixel: Int): Int = {
      var found = 0
      withWall(card, meadow, seen, hasRays) { (app, ground) =>
        app.settings = app.settings.copy(rays = RaySettings(perPixel = perPixel))
        draw(app, ground, eye(meadow), frames = 4)
        assert(ground.isReady)
        found = app.scene.objectsTaken
      }
      found
    }
    val none = objects(hasRays = false, perPixel = 1)
    assert(objects(hasRays = true, perPixel = 0) == none && objects(hasRays = true, perPixel = 1) == none + 5)
  }
}
