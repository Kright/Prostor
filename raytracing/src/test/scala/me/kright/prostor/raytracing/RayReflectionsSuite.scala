package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice, VulkanRays}

import scala.collection.immutable.ArraySeq

class RayReflectionsSuite extends SceneSuite, VulkanRays {
  private val zero = Pga3dPoint(0, 0, 0)
  private val chrome = Material("chrome", baseColor = LinearColor.white, metallic = 1, roughness = 0.1)

  private def withTraced[T](environment: Environment, types: MaterialType[?]*)(body: (Scene, SceneRays) => T)(using VulkanDevice): T = withScope { scope =>
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), new OneVersion(0), types.to(ArraySeq), small, reflections = RayReflections))
    body(scene, scope(new SceneRays(glsl, scene)))
  }

  private def stand(scene: Scene, mesh: Mesh, material: Material, at: Placement): SceneNode = scene.add(scene.load(Model(mesh, material)), at)

  /** @param between after rays, before the displays */
  private def frame(scene: Scene, rays: SceneRays, viewpoint: Viewpoint)(between: (VulkanCommandList, SceneSelection, HdrPicture) => Unit = (_, _, _) => ())
                   (using VulkanDevice): HdrTestPixels = withPicture(viewpoint) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    device.queue.run("test/traced") { list =>
      val seen = scene.select(list, viewpoint)
      rays.follow(list, seen)
      between(list, seen, picture)
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      scene.blended(list, draws)
      picture.resolve(list)
    }
    HdrTestPixels.of(picture)
  }

  private def settled(scene: Scene, rays: SceneRays, viewpoint: Viewpoint)(using VulkanDevice): HdrTestPixels = {
    for (_ <- 0 until 8) frame(scene, rays, viewpoint)()
    assert(rays.pending == 0)
    frame(scene, rays, viewpoint)()
  }

  /** things that are traced, of all kinds, and one that is not */
  private def row(scene: Scene): Unit = {
    val sphere = TestShapes.sphere(rings = 24)
    val materials = ArraySeq(
      RayMaterial(Material("paint", baseColor = LinearColor(0.4, 0.02, 0.02), roughness = 0.1)),
      RayMaterial(Material("cut", MaterialState.CutOut(0.5), metallic = 1, roughness = 0.2, doubleSided = true)),
      RayMaterial(Material("glass", transmission = 0.8, roughness = 0.05, doubleSided = true)),
      Material("plain", roughness = 0.1))
    for ((material, i) <- materials.zipWithIndex) stand(scene, sphere, material, ahead(9, x = 2.2 * i - 3.3, y = -1))
    stand(scene, TestShapes.wall(3), MirrorMaterial(Material("silver", baseColor = LinearColor.white)), ahead(8, y = 1.8))
    for (x <- ArraySeq(-3, 0, 3)) stand(scene, sphere, glowing(s"behind $x", color = LinearColor(3, 0, 5)), ahead(-6, x, y = 1))
  }

  deviceTest("without rays, never asked for or switched off, a picture is that of a scene without reflections bit for bit, and again after them") {
    val viewpoint = looking(zero, 320, 160)
    val plain = withScene(daylight, new OneVersion(0)) { scene =>
      row(scene)
      drawn(scene, viewpoint)
    }
    withTraced(daylight) { (scene, rays) =>
      row(scene)
      requireEqual(drawn(scene, viewpoint), plain, "never asked for")
      val traced = settled(scene, rays, viewpoint).save("rays-row")
      val differ = differing(traced, plain)
      // from the right: paint, a cut-out, glass and what is not marked; the mirror is over them
      val changed = for (x <- Seq(230, 183, 137, 90)) yield differ.exists((atX, atY) => atY > 80 && Math.abs(atX - x) < 20)
      assert(changed == Seq(true, true, true, false) && differ.exists(_.y < 75), s"$changed")
      rays.settings = RaySettings(perPixel = 0)
      requireEqual(frame(scene, rays, viewpoint)(), plain, "switched off")
      rays.settings = RaySettings()
      requireEqual(frame(scene, rays, viewpoint)(), traced, "switched on again")
    }
  }

  deviceTest("a thing that gets finer and coarser is in the reflections as one that is loaded so, bit for bit") {
    val viewpoint = looking(zero, 200, 200)
    val whole = LeveledShapes.ball(LinearColor(0.9, 0.5, 0.2))
    def stands(scene: Scene, first: Int): (model: SceneModel, mesh: Mesh) = {
      stand(scene, TestShapes.wall(20), MirrorMaterial(chrome), ahead(4))
      val mesh = LeveledShapes.from(first, whole)
      val model = scene.load(Model(mesh, Material("ball", roughness = 0.5)))
      scene.add(model, ahead(-3, x = 0.4))
      (model, mesh)
    }

    withTraced(daylight) { (scene, rays) =>
      val (model, mesh) = stands(scene, first = 3)
      var before = settled(scene, rays, viewpoint)
      for (first <- ArraySeq(0, 2, 1, 3)) {
        scene.change(scene.loadLevels(model, ArraySeq((of = mesh, now = LeveledShapes.from(first, whole))), ArraySeq.empty))
        val after = settled(scene, rays, viewpoint)
        requireEqual(after, withTraced(daylight) { (scene, rays) =>
          stands(scene, first)
          settled(scene, rays, viewpoint)
        }, s"from $first on")
        assert(differing(after, before).nonEmpty)
        before = after
      }
    }
  }

  deviceTest("a sea of two triangles of 120 km mirrors the sky in a mirror and not itself: no grain") {
    val far = 60_000.0
    withTraced(daylight) { (scene, rays) =>
      rays.settings = RaySettings(metres = 4000)
      val downwards = SolidMesh.pane("downwards", Pga3dPoint(-6, -3, 4.5), Pga3dPoint(-6, 3, 3.5), Pga3dPoint(6, 3, 3.5), Pga3dPoint(6, -3, 4.5))
      stand(scene, downwards, RayMaterial(chrome), Placement.id)
      val sea = SolidMesh.pane("sea", Pga3dPoint(-far, 0, far), Pga3dPoint(far, 0, far), Pga3dPoint(far, 0, -far), Pga3dPoint(-far, 0, -far))
      stand(scene, sea, Material("sea", baseColor = LinearColor(0.004, 0.022, 0.036), roughness = 0.1), Placement.at(0, -37.3, 0))
      val seen = settled(scene, rays, looking(zero, 200, 200)).save("rays-sea")
      val grains = (for (y <- 10 until 190; x <- 10 until 190) yield Math.abs(seen.nits(x, y).b / seen.nits(x + 1, y).b - 1)).count(_ > 0.03)
      assert(grains < 20)
    }
  }

  deviceTest("a mirror that has a picture by a camera sends no ray") {
    val viewpoint = looking(zero, 160, 160)
    withTraced(daylight) { (scene, rays) =>
      stand(scene, TestShapes.wall(20), MirrorMaterial(chrome), ahead(4))
      stand(scene, TestShapes.sphere(rings = 24), Material("ball", roughness = 0.5), ahead(-6))
      settled(scene, rays, viewpoint)
      def mirrored(byCamera: Boolean, rayCount: Int): HdrTestPixels = {
        scene.mirrors.choice = if (byCamera) MirrorsByCamera else MirrorsByRays
        rays.settings = RaySettings(perPixel = rayCount)
        frame(scene, rays, viewpoint)((list, seen, picture) => scene.mirrors.draw(list, seen, picture)())
      }
      val pictured = mirrored(byCamera = true, rayCount = 1)
      requireEqual(mirrored(byCamera = true, rayCount = 0), pictured, "a picture")
      assert(differing(mirrored(byCamera = false, rayCount = 1), pictured).nonEmpty)
    }
  }

  deviceTest("a mirror in a mirror is seen in as many turns as it takes") {
    withTraced(dark) { (scene, rays) =>
      val silver = MirrorMaterial(Material("silver", baseColor = LinearColor.white))
      stand(scene, TestShapes.wall(40), silver, ahead(4))
      stand(scene, TestShapes.wall(40), silver, Placement.at(0, 0, -4, yaw = Math.PI))
      stand(scene, TestShapes.sphere(rings = 24), glowing("ball"), Placement.at(1.5, 0, 2, scale = 0.5))
      val viewpoint = looking(zero, 200, 200)
      // the ball stands at 2, its image at 6, that in the mirror behind at -10, and the image of this one at 18
      val x = (100 - 1.5 * pixelsOfMetre(200, 18, fovY = 0.8)).toInt
      val nits = for (turns <- 1 to 3) yield {
        rays.settings = RaySettings(turns = turns)
        settled(scene, rays, viewpoint).save(s"rays-turns-$turns").nits(x, 100).r
      }
      assert(nits(0) == 0 && nits(1) > 0.9 * glow && nits(2) > 0.9 * glow, s"$nits")
    }
  }

  deviceTest("a pane in a mirror takes a share of what is behind it and all else goes on, until glass is switched off") {
    withTraced(dark) { (scene, rays) =>
      stand(scene, TestShapes.wall(20), MirrorMaterial(Material("silver", baseColor = LinearColor.white)), ahead(4))
      stand(scene, TestShapes.sphere(rings = 24), glowing("ball"), ahead(-6))
      stand(scene, TestShapes.wall(2), Material("pane", baseColor = LinearColor(0.5, 0.5, 0.5), transmission = 1, roughness = 0.05, doubleSided = true), ahead(-3))
      def middle(): Double = settled(scene, rays, looking(zero, 64, 64)).nits(32, 32).r / glow

      val behindGlass = middle()
      rays.settings = RaySettings(hasGlass = false)
      val without = middle()
      rays.settings = RaySettings()
      assert(Math.abs(behindGlass - 0.48) < 0.04 && Math.abs(without - 1) < 0.02 && middle() == behindGlass, s"$behindGlass, $without")
    }
  }

  deviceTest("a coloured pane in a mirror takes from each channel of what is behind it its own share") {
    withTraced(dark) { (scene, rays) =>
      val amber = LinearColor(0.9, 0.35, 0.02)
      stand(scene, TestShapes.wall(20), MirrorMaterial(Material("silver", baseColor = LinearColor.white)), ahead(4))
      stand(scene, TestShapes.sphere(rings = 24), glowing("ball"), ahead(-6))
      stand(scene, TestShapes.wall(2), Material("pane", baseColor = amber, transmission = 1, roughness = 0.05, doubleSided = true), ahead(-3))
      val seen = settled(scene, rays, looking(zero, 64, 64)).nits(32, 32)
      for ((found, share) <- ArraySeq(seen.r -> amber.r, seen.g -> amber.g, seen.b -> amber.b)) assert(Math.abs(found / glow - 0.96 * share) < 0.04 * share + 2e-3, s"$seen")
    }
  }

  deviceTest("a ball with a rough base is brighter at its edge when its light comes from the eye, and as bright in a mirror") {
    val viewpoint = looking(zero, 200, 200)
    val edge = 100 + (0.93 * pixelsOfMetre(200, 14, fovY = 0.8)).toInt
    def seen(isMirrored: Boolean, diffuseRoughness: Double): Double = {
      val sun = DirectionalLight(Pga3dVector(0, 0, if (isMirrored) 1 else -1), Illuminance(10_000, 10_000, 10_000))
      withTraced(new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), sun)) { (scene, rays) =>
        val soil = Material("soil", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = 1, diffuseRoughness = diffuseRoughness)
        stand(scene, TestShapes.sphere(rings = 64), soil, ahead(if (isMirrored) -6 else 14))
        if (isMirrored) stand(scene, TestShapes.wall(20), MirrorMaterial(Material("silver", baseColor = LinearColor.white)), ahead(4))
        settled(scene, rays, viewpoint).nits(edge, 100).r
      }
    }

    val (plain, rough) = (seen(isMirrored = true, 0), seen(isMirrored = true, 1))
    assert(rough > 1.4 * plain && plain > 0, s"$rough, $plain")
    assert(Math.abs(rough / seen(isMirrored = false, 1) - 1) < 0.05)
  }

  deviceTest("a black wall mirrors as much of a bright thing as its weight of the reflection says, nothing at 0") {
    def seen(specular: Double): Double = withTraced(dark) { (scene, rays) =>
      stand(scene, TestShapes.wall(6), RayMaterial(Material("plastic", baseColor = LinearColor.black, roughness = 0.05, specular = specular)), ahead(4))
      stand(scene, TestShapes.wall(20), glowing("bright", color = LinearColor(100, 100, 100)), ahead(-5))
      settled(scene, rays, looking(zero, 64, 64)).nits(32, 32).r
    }

    val whole = seen(1)
    assert(whole > 0.03 * 100 * glow && Math.abs(seen(0.4) / whole - 0.4) < 0.01 && seen(0) == 0, s"$whole")
  }

  deviceTest("a black ball with a part of its reflection is as bright in a mirror, which rays see, as by itself") {
    val viewpoint = looking(zero, 200, 200)
    def seen(isMirrored: Boolean, specular: Double, silver: LinearColor = LinearColor.white): Double = {
      val sun = DirectionalLight(Pga3dVector(0, 0, if (isMirrored) 1 else -1), Illuminance(10_000, 10_000, 10_000))
      withTraced(new PlainEnvironment(Radiance(3000, 3000, 3000), Radiance(3000, 3000, 3000), sun)) { (scene, rays) =>
        val plastic = Material("plastic", baseColor = LinearColor.black, roughness = 0.6, specular = specular)
        stand(scene, TestShapes.sphere(rings = 64), plastic, ahead(if (isMirrored) -6 else 14))
        if (isMirrored) stand(scene, TestShapes.wall(20), MirrorMaterial(Material("silver", baseColor = silver)), ahead(4))
        settled(scene, rays, viewpoint).nits(100, 100).r
      }
    }

    val whole = seen(isMirrored = false, 1)
    for (specular <- ArraySeq(1.0, 0.4)) {
      val (byItself, mirrored) = (seen(isMirrored = false, specular), seen(isMirrored = true, specular))
      assert(Math.abs(mirrored / byItself - 1) < 0.05 && Math.abs(byItself / whole - specular) < 0.01, s"$specular: $byItself, $mirrored of $whole")
    }
    val ofMirrorItself = seen(isMirrored = true, 1, silver = LinearColor.black)
    assert(seen(isMirrored = false, 0) == 0 && seen(isMirrored = true, 0) == ofMirrorItself && ofMirrorItself < 0.02 * whole, s"$ofMirrorItself")
  }

  deviceTest("a leaf before the sun is as bright in a mirror as by itself, and black there without its share") {
    def seen(isMirrored: Boolean, share: Double): Double = {
      val sun = DirectionalLight(Pga3dVector(0, 0, if (isMirrored) -1 else 1), Illuminance(10_000, 10_000, 10_000))
      withTraced(new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), sun)) { (scene, rays) =>
        val leaf = Material("leaf", baseColor = LinearColor(0.2, 0.4, 0.1), roughness = 1, diffuseTransmission = share)
        stand(scene, TestShapes.wall(3), leaf, if (isMirrored) Placement.at(0, 0, -6, yaw = Math.PI) else ahead(14))
        if (isMirrored) stand(scene, TestShapes.wall(20), MirrorMaterial(Material("silver", baseColor = LinearColor.white)), ahead(4))
        settled(scene, rays, looking(zero, 200, 200)).nits(100, 100).g
      }
    }

    val byItself = seen(isMirrored = false, 0.5)
    assert(byItself > 300 && Math.abs(seen(isMirrored = true, 0.5) / byItself - 1) < 0.02 && seen(isMirrored = true, 0) < 0.01 * byItself, s"$byItself")
  }

  deviceTest("a flat side whose picture moves by a tenth of a pixel a frame changes along the mirrored edge alone") {
    withTraced(dark) { (scene, rays) =>
      val side = stand(scene, TestShapes.wall(6, cells = 7), RayMaterial(Material("paint", baseColor = LinearColor.black, metallic = 0, roughness = 0.05)), ahead(4))
      stand(scene, TestShapes.wall(20), glowing("bright", color = LinearColor(100, 100, 100)), Placement.at(10.3, 0, -5))
      val viewpoint = looking(zero, 200, 200)
      val pixel = 1 / pixelsOfMetre(200, 1, fovY = 0.8)
      settled(scene, rays, viewpoint)
      val pictures = for (i <- 0 until 25) yield {
        scene.move(side, Placement.at(0, 0, 4, yaw = 0.05 * i * pixel).pose)
        frame(scene, rays, viewpoint)()
      }
      val bright = pictures.head.nits(50, 100).r
      val changed = for ((before, after) <- pictures.zip(pictures.tail)) yield before.all.count((x, y) => Math.abs(before.nits(x, y).r - after.nits(x, y).r) > 0.02 * bright)
      assert(bright > 0.02 * 100 * glow && pictures.head.nits(150, 100).r == 0)
      assert(changed.max <= 200 && changed.sum > 0, s"$changed of 200 rows")
    }
  }

  deviceTest("a type of one's own mirrors the world if it says so, and what is rough the sky") {
    val text = "Surface surface(SurfacePoint at, MaterialRow row, NoParameters own) { Surface s = standardSurface(at, row); s.color *= 0.5; return s; }"
    def lacquer(isTraced: Boolean): MaterialType[NoParameters] = MaterialType("lacquer", text, isTraced = isTraced)((_, _) => NoParameters())

    def middle(isTraced: Boolean, roughness: Double): Double = withTraced(dark, lacquer(isTraced)) { (scene, rays) =>
      stand(scene, TestShapes.wall(20), chrome.copy(roughness = roughness, slot = MaterialSlot("lacquer", Map.empty, Map.empty)), ahead(4))
      stand(scene, TestShapes.sphere(rings = 24), glowing("ball"), ahead(-6))
      settled(scene, rays, looking(zero, 64, 64)).nits(32, 32).r / glow
    }
    val (traced, sky, rough) = (middle(isTraced = true, roughness = 0.1), middle(isTraced = false, roughness = 0.1), middle(isTraced = true, roughness = 0.7))
    assert(Math.abs(traced - 0.5) < 0.03 && sky == 0 && rough == 0, s"$traced, $sky, $rough")
  }

  test("a material with a type of its own is not marked") {
    val own = chrome.copy(slot = MaterialSlot("lacquer", Map.empty, Map.empty))
    assert(intercept[IllegalArgumentException](RayMaterial(own)).getMessage.nn.contains("material 'chrome' has a type of its own, 'lacquer'"))
  }
}
