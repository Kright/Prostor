package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuArray

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The polished body of a car whose panels lie so close over their sheets that a ray which begins at another version than it meets sees the sheet: dark patches. */
class PanelledPaintSuite extends SceneSuite, VulkanRays {
  private val paint = RayMaterial(Material("paint", baseColor = LinearColor(0.3, 0.02, 0.02), roughness = 0.08))
  private val sheet = Material("sheet", baseColor = LinearColor(0.02, 0.02, 0.02), roughness = 0.9)
  private val beside: Viewpoint = {
    val eye = Pga3dPoint(2.6, 0.7, 3.6)
    val pose = Pga3dTranslator.addVector(eye.toVectorUnsafe).geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, 1), (Pga3dPoint(0, 0, 0.3) - eye).normalizedByNorm))
    Viewpoint(eye, ArraySeq(ViewGroup(Camera(pose, 0.8, 1280.0 / 800), x = 0, y = 0, 1280, 800)))
  }

  private def withStreet(lods: LodRule[?])(body: (Scene, SceneRays) => Unit)(using VulkanDevice): Unit = withScope { scope =>
    val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), lods, ArraySeq.empty, small, reflections = RayReflections))
    def box(name: String, color: LinearColor, x: Double, y: Double, z: Double, toX: Double, toY: Double, toZ: Double): Unit =
      scene.add(scene.load(Model(SolidMesh.box(name, x, y, z, toX, toY, toZ), Material(name, baseColor = color, roughness = 0.9))), Placement.id)
    box("road", LinearColor(0.2, 0.2, 0.2), -60, -1, -60, 60, -0.8, 60)
    for (i <- 0 until 8) {
      box(s"left $i", LinearColor(0.6, 0.5, 0.3), 12, -1, -40 + 12.0 * i, 20, 5 + i % 3, -31 + 12.0 * i)
      box(s"right $i", LinearColor(0.3, 0.5, 0.6), -20, -1, -40 + 12.0 * i, -12, 5 + (i + 1) % 3, -31 + 12.0 * i)
    }
    val rays = scope(new SceneRays(glsl, scene))
    settle(scene, rays)
    body(scene, rays)
  }

  private def body(scene: Scene): SceneModel = scene.load(PanelledBody(paint, sheet)(using Arena.ofAuto()))

  private def frame(scene: Scene, rays: SceneRays)(using VulkanDevice): (picture: HdrTestPixels, chosen: Seq[ChosenVersion]) = withPicture(beside) { picture =>
    withScope { scope =>
      scene.prepare(picture.colorOverDepth.targets)
      var chosen: VulkanReadback | Null = null
      var count = 0
      device.queue.run("test/body") { list =>
        val seen = scene.select(list, beside)
        rays.follow(list, seen)
        val draws = scene.prepass(list, seen, picture)
        scene.opaque(list, draws)
        scene.blended(list, draws)
        picture.resolve(list)
        count = seen.objectCount
        chosen = scope(new VulkanReadback("test/chosen", count * 4L))
        list.read(seen.chosen.buffer.slice(0, count), chosen.nn)
      }
      val versions = GpuArray[ChosenVersion](chosen.nn.await())
      (picture = HdrTestPixels.of(picture), chosen = Seq.tabulate(count)(versions(_)))
    }
  }

  private def settle(scene: Scene, rays: SceneRays)(using VulkanDevice): HdrTestPixels = {
    var quiet = 0
    while (quiet < 5) {
      frame(scene, rays)
      quiet = if (rays.pending == 0) quiet + 1 else 0
    }
    frame(scene, rays).picture
  }

  /** pixels that differ by over a tenth */
  private def offBetween(one: HdrTestPixels, other: HdrTestPixels): Int =
    one.all.count((x, y) => Math.abs(one.nits(x, y).g - other.nits(x, y).g) > 0.1 * other.nits(x, y).g)

  deviceTest("a body that comes is right in the first frame it is seen in, some ten frames after it was read, and none is seen till then") {
    withStreet(new LodByError(1)) { (scene, rays) =>
      val root = scene.add(Placement.id)
      val empty = frame(scene, rays).picture
      val node = scene.addWaiting(body(scene), Placement.id, under = root)
      var frames = 0
      while (!scene.letStand(node)) {
        assert(offBetween(frame(scene, rays).picture, empty) == 0 && frames < 30)
        frames += 1
      }
      info(s"$frames frames for 200 meshes")
      val first = frame(scene, rays).picture
      assert(offBetween(first, empty) > 100_000)
      assert(offBetween(first, settle(scene, rays)) == 0)
    }
  }

  deviceTest("in each frame of a change to coarser versions, and to finer ones, the picture is that of the versions it has when all of their structures are there") {
    val lods = new LodByError(2, band = 0)
    withStreet(lods) { (scene, rays) =>
      val node = scene.add(body(scene), Placement.id)
      settle(scene, rays)
      def changed(pixels: Double): Unit = {
        lods.pixels = pixels
        val seen = Seq.fill(9)(frame(scene, rays))
        assert(seen.map(_.chosen).distinct.size > 3, "by and by")
        for ((picture, chosen) <- seen) {
          for (panel <- node.children) {
            val slot = chosen.indices.find(scene.tables.objects.partAt(_) eq panel.parts(0)).get
            scene.fixVersion(panel, panel.parts(0).mesh.lodOf(chosen(slot).shownWith(1).version))
          }
          assert(chosen.forall(!_.isBetweenVersions) && offBetween(picture, settle(scene, rays)) < 20)
        }
        node.children.foreach(scene.fixVersion(_, null))
        settle(scene, rays)
      }

      changed(pixels = 8)
      changed(pixels = 0.5)
    }
  }

  deviceTest("in the middle of a switch the paint is that of either version, for each of the two is mirrored by its own") {
    val lods = new LodByError(0.5)
    withStreet(lods) { (scene, rays) =>
      scene.add(body(scene), Placement.id)
      def offBySwitch(perPixel: Int): Int = {
        rays.settings = RaySettings(perPixel)
        val Seq(soft, hard) = Seq(0.3, 0.0).map { band =>
          lods.band = band
          val picture = settle(scene, rays)
          assert(frame(scene, rays).chosen.exists(_.isBetweenVersions) == (band > 0))
          picture
        }: @unchecked
        offBetween(soft, hard)
      }

      val inSky = offBySwitch(perPixel = 0)
      assert(inSky < 300 && offBySwitch(perPixel = 1) < inSky + 1000)
    }
  }
}
