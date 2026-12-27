package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{Environment, HdrPicture, Viewpoint}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** A scene and the maps of its sun, frame after frame, without a picture. */
final class SunScene(compiler: ShaderCompiler, environment: Environment, settings: SunShadows, lods: LodRule[?],
                     precise: PreciseShadows = PreciseShadows())(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val scene: Scene = scope(new Scene(compiler, environment, HdrPicture.formats(), lods))
  scene.prepare(ShadowImage.formats)
  private val culler = scope(new ShadowCuller(compiler))
  val boxes: PreciseBoxes = scope(new PreciseBoxes(precise))
  val maps: SunMaps = scope(new SunMaps(scene, settings, boxes))
  private val light = new FrameLamps
  private val probe = scope(new ShadowProbe(compiler, "sunShare", LightGlsl.sunShadow))

  /** rectangles drawn by the last frame */
  var drawn = 0

  /** @return the shares at `places` of the world, on triangles with these normals */
  def frame(viewpoint: Viewpoint, places: ArraySeq[(place: Pga3dPoint, triangle: Pga3dVector)] = ArraySeq.empty, number: Int = 0): ArraySeq[Double] = {
    device.queue.run("test/frame") { list =>
      val seen = scene.select(list, viewpoint)
      val draws = culler.begin(list, seen)
      maps.plan(list, seen, draws)
      drawn = draws.size
      culler.cull(list, draws)
      maps.draw(list)
      maps.write(list, seen)
      light.write(list, viewpoint, count = 0, sun = maps)(_ => throw new IllegalStateException)
      probe.ask(list, light.address, viewpoint.origin, places.map((place, triangle) => ProbedPlace(place, triangle, number)))
    }.await()
    culler.tell()
    probe.shares()
  }

  /** begins a frame that is given up after its maps are drawn */
  def giveUp(viewpoint: Viewpoint): Unit = device.queue.record("test/given up") { list =>
    val seen = scene.select(list, viewpoint)
    val draws = culler.begin(list, seen)
    maps.plan(list, seen, draws)
    culler.cull(list, draws)
    maps.draw(list)
  }.close()

  /** frames till one that draws nothing
   *
   * @return how many */
  def settle(viewpoint: Viewpoint): Int = {
    var frames = 1
    frame(viewpoint)
    while (drawn > 0) {
      frame(viewpoint)
      frames += 1
      require(frames < 500, "the maps are drawn for ever")
    }
    frames
  }

  override def close(): Unit = scope.close()
}
