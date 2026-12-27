package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{DirectionalLight, Environment, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** Clouds over a clear sky, whose light they take and give, and their shadow, for who is under them, among them or over them. Their pictures are computed inside
 * [[write]], a part in each list, and all of them at once after a jump of the viewpoint, 7 ms of an RTX 4080 under them. One thread at a time.
 *
 * @param sky stays with who made it: its sun, moon and planet are set there */
final class CloudySky(val sky: SkyEnvironment, compiler: ShaderCompiler, detail: CloudsDetail = CloudsDetail())(using VulkanDevice)
  extends Environment, AutoCloseable {
  /** hold from the next frame on; the sky goes over to them within a second */
  var clouds: Clouds = Clouds()

  private val scope = new CloseableScope
  private val programs = scope.addOrCloseScope(new CloudPrograms(compiler))
  /** null until there are clouds: a clear sky takes no memory for them */
  private var map: CloudMap | Null = null
  /** one for each place that a list is seen from */
  private val views = scope.addOrCloseScope(new VulkanHeldPool[CloudsView](() => new CloudsView(programs, sky.programs, map.nn, detail), _ => forget()))
  private val drift = new CloudDrift
  private var seconds = 0.0

  /** the wind carries them on */
  def advance(seconds: Double): Unit = {
    drift.advance(seconds, clouds)
    this.seconds += seconds
  }

  override val glsl: GlslPiece = CloudySky.glsl

  /** those of the clear sky: what clouds hide of the first is `sunThrough` */
  override def lights: ArraySeq[DirectionalLight] = sky.lights

  override def below: SkyEnvironment = sky

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    val ofSky = sky.write(list, viewpoint)
    val now = clouds
    if (now.isNone) {
      forgetViews()
      return list.write(NoCloudsSeen(ofSky, isNone = 1)).untyped
    }

    prepareMap(list, now.seed)
    val view = viewFor(list, viewpoint.position)
    if (views.give(view, list)) {
      view.prepare(list, now, viewpoint, drift, seconds, sky, ofSky)
    }
    view.write(list, now, viewpoint, drift, sky, ofSky)
  }

  override def close(): Unit = scope.close()

  /** what a list that was given up was to compute is not there */
  private def forget(): Unit = {
    forgetViews()
    val places = map
    if (places != null) places.forget()
  }

  private def prepareMap(list: VulkanCommandList, seed: Int): Unit = {
    val places = mapMade()
    if (programs.areOther()) forget()
    if (!places.isOf(seed)) forgetViews()
    places.prepare(list, seed)
  }

  private def mapMade(): CloudMap = {
    val before = map
    if (before != null) return before

    val made = scope(new CloudMap(programs))
    map = made
    made
  }

  /** the one that was near, else one that this list does not read */
  private def viewFor(list: VulkanCommandList, position: Pga3dPoint): CloudsView = {
    var i = 0
    while (i < views.size) {
      if (views(i).isNear(position)) return views(i)
      i += 1
    }
    views.freeFor(list)
  }

  /** all is computed at once in the next list */
  private[sky] def forgetViews(): Unit = {
    var i = 0
    while (i < views.size) {
      views(i).forget()
      i += 1
    }
  }
}


object CloudySky {
  /** the same for all of them, so passes may be compiled before there is one */
  val glsl: GlslPiece = CloudGlsl.sky
}
