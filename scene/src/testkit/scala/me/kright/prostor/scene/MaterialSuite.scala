package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.{LinearColor, Material, MaterialState, Placement}
import me.kright.prostor.vulkan.VulkanDevice
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** Things drawn by the pipelines of materials, seen by a camera at zero that looks along z. */
trait MaterialSuite extends SceneTablesSuite {
  protected val black = Radiance(0, 0, 0)
  protected val dark = new PlainEnvironment(black, black, DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
  /** cd/m² */
  protected val glow = 1000.0

  /** what shows nothing but its emission in the [[dark]] */
  protected def glowing(name: String, state: MaterialState = MaterialState.Opaque, color: LinearColor = LinearColor.white): Material = {
    Material(name, state, baseColor = LinearColor.black, emission = LinearColor(color.r * glow, color.g * glow, color.b * glow))
  }

  protected def ahead(distance: Double, x: Double = 0, y: Double = 0): Placement = {
    Placement(Pga3dTranslator.addVector(Pga3dVector(x, y, distance)).toMotor)
  }

  protected def cameraOf(width: Int, height: Int, fovY: Double = 0.5): Camera = Camera(Pga3dMotor.id, fovY, width.toDouble / height)

  /** by pixels of a picture of this height, of a metre at `distance` */
  protected def pixelsOfMetre(height: Int, distance: Double, fovY: Double = 0.5): Double = height / (2 * Math.tan(fovY / 2) * distance)

  protected def withDraws[T](environment: Environment, types: MaterialType[?]*)(body: PlainDraws => T)(using VulkanDevice): T = {
    withScope(scope => body(scope(new PlainDraws(glsl, environment, types.to(ArraySeq)))))
  }

  protected def drawn(draws: PlainDraws, camera: Camera, width: Int, height: Int, samples: Int, things: PlainThing*)(using VulkanDevice): HdrTestPixels = {
    withScope { scope =>
      val picture = scope(new HdrPicture("test", width, height, samples = samples))
      draws.prepare(picture.colorOverDepth.targets)
      device.queue.run("test/draw")(draws.draw(_, Viewpoint(camera, picture), picture, things.to(ArraySeq)))
      HdrTestPixels.of(picture)
    }
  }

  /** what is drawn where there is nothing */
  protected def background(draws: PlainDraws, viewpoint: Viewpoint, picture: HdrPicture)(using VulkanDevice): HdrTestPixels = {
    val back = viewpoint.origin - Pga3dVector(0, 0, 10)
    val unseen = draws.thing(TestShapes.wall(0.01), Material("unseen"), Placement(Pga3dTranslator.addVector(back.toVectorUnsafe).toMotor))
    device.queue.run("test/background")(draws.draw(_, viewpoint, picture, ArraySeq(unseen)))
    HdrTestPixels.of(picture)
  }
}
