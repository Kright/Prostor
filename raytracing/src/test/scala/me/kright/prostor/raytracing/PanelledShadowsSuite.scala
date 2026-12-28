package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The sun on a body of panels that are drawn in coarser versions until their structures are built: a map that has kept those lies over the finer ones as dark spots. */
class PanelledShadowsSuite extends SceneSuite, VulkanRays {
  private val paint = RayMaterial(Material("paint", baseColor = LinearColor(0.5, 0.1, 0.1), roughness = 0.2))
  private val sheet = Material("sheet", baseColor = LinearColor(0.02, 0.02, 0.02), roughness = 0.9)
  private val away = Placement.at(-30, 0, 60)

  private def at(eye: Pga3dPoint): Viewpoint = {
    val pose = Pga3dTranslator.addVector(eye.toVectorUnsafe).geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, 1), (Pga3dPoint(0, 0, 0) - eye).normalizedByNorm))
    Viewpoint(eye, ArraySeq(ViewGroup(Camera(pose, 0.8, 1280.0 / 800), x = 0, y = 0, 1280, 800)))
  }

  private def offBetween(one: HdrTestPixels, other: HdrTestPixels): Int =
    one.all.count((x, y) => Math.abs(one.nits(x, y).g - other.nits(x, y).g) > 0.1 * other.nits(x, y).g)

  /** @param place of the body at first
   *  @param from  the eye at first
   *  @param comes to the eye, or the eye to it */
  private def comesNear(name: String, place: Placement, from: Pga3dPoint)(comes: (Scene, SceneNode) => Unit)(using VulkanDevice): Unit = withScope { scope =>
    val shaded = new ShadedScene(scope, glsl, daylight, new LodByError(1), small, 1280, 800)
    val (scene, rays) = (shaded.scene, shaded.rays)
    scene.add(scene.load(Model(SolidMesh.box("road", -60, -1, -60, 60, -0.8, 60), Material("road", roughness = 0.9))), Placement.id)
    val body = scene.add(scene.load(PanelledBody(paint, sheet, dents = 0.02)(using Arena.ofAuto())), place)
    var quiet = 0
    while (quiet < 5) {
      shaded.frame(at(from))
      quiet = if (rays.pending == 0) quiet + 1 else 0
    }

    comes(scene, body)
    val near = at(Pga3dPoint(2.6, 1.6, -3.6))
    val frames = Seq.tabulate(20) { i =>
      val (kept, anew) = shaded.frame(near)
      if (i == 19) kept.save(name)
      (off = offBetween(kept, anew), picture = kept, pending = rays.pending)
    }
    val off = frames.map(_.off)
    // not 0: after a jump of the eye the depth of a level begins elsewhere than that of a new one, with all versions there too
    assert(off.max < 50, off)
    val whole = frames.indexWhere(_.pending == 0, from = 2)
    assert(whole > 5 && offBetween(frames(whole - 3).picture, frames.last.picture) > 1000, "versions have changed")
    assert(frames.drop(whole).forall(frame => offBetween(frame.picture, frames.last.picture) == 0), "from the first frame in which nothing is pending")
  }

  deviceTest("a body that is put before the eye has in each frame the shadows of the versions it is drawn in") {
    comesNear("a body put before the eye", away, from = Pga3dPoint(2.6, 1.6, -3.6))((scene, body) => scene.move(body, Placement.id))
  }

  deviceTest("a body that stands has them too as the eye is put before it") {
    comesNear("an eye put before a body", Placement.id, from = Pga3dPoint(0, 1.6, 60))((_, _) => ())
  }
}
