package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{EyeField, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.mutable.ArrayBuffer

/** Clouds for one viewpoint: the pictures of two moments are shown, one going over into the other, while those of the next one are computed. */
private[sky] final class CloudsView(programs: CloudPrograms, ofSky: SkyPrograms, map: CloudMap, detail: CloudsDetail)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val mix = scope.addOrCloseScope(new CloudMix(programs, detail))
  private var first = scope.addOrCloseScope(new CloudKey(programs, ofSky, map, detail))
  private var second = scope.addOrCloseScope(new CloudKey(programs, ofSky, map, detail))
  private var next = scope.addOrCloseScope(new CloudKey(programs, ofSky, map, detail))
  private val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
  private val under = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, wrapV = VulkanWrap.ClampToEdge))
  private val repeating = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.Repeat, VulkanWrap.Repeat))

  /** one for each viewpoint of a list, in their order */
  private val nears = ArrayBuffer[CloudsNear]()
  /** how many of them the last list has */
  private var asked = 0

  private var isMade = false
  /** both pictures are `second` */
  private var isOne = true
  /** of [[next]], and the share of [[second]] in what is shown */
  private var done = 0.0
  private var seconds = 0.0
  private var eye = Pga3dPoint(0, 0, 0)
  /** where it was when [[next]] was begun, or where it has leapt to since */
  private var eyeBefore = Pga3dPoint(0, 0, 0)
  private var clear: SkyData | Null = null
  /** `clear` with the light of clouds in it */
  private var cloudy: SkyData | Null = null

  def isNear(position: Pga3dPoint): Boolean = isMade && (position - eye).norm < CloudsView.near

  def forget(): Unit = isMade = false

  private def before: CloudKey = if (isOne) second else first

  /** The pictures for this list, to which one part more is computed.
   *
   * @param seconds of the clouds since they are there */
  def prepare(list: VulkanCommandList, clouds: Clouds, viewpoint: Viewpoint, drift: CloudDrift, seconds: Double, sky: SkyEnvironment, skyData: GpuUntypedAddress): Unit = {
    val position = viewpoint.position
    val height = viewpoint.origin.y
    val hasJumped = !isNear(position) || (second.sun antiDotI sky.heavens.sun) < CloudsView.sameSun
    // a picture that stands still goes on too: the eye may move
    val passed = if (seconds > this.seconds) Math.min(seconds - this.seconds, CloudsView.longestStep) else CloudsView.usualStep
    this.seconds = seconds
    // set down elsewhere, and will not go on so: else the next picture would be drawn for an eye as far beyond
    if ((position - eye).norm > CloudsView.fastest * passed) eyeBefore = position
    eye = position
    asked = 0
    if (hasJumped) {
      second.begin(clouds, position, drift, sky)
      second.work(list, 1, sky, skyData, height)
      isOne = true
      isMade = true
      begin(clouds, drift, sky, forecast = 0)
    } else {
      val to = done + passed / detail.seconds
      next.work(list, Math.min(to, 1), sky, skyData, height)
      done = to
      if (to >= 1) {
        val oldest = first
        first = second
        second = next
        next = oldest
        isOne = false
        begin(clouds, drift, sky, forecast = 1.5)
        done = Math.min(to - 1, 0.5)
        next.work(list, done, sky, skyData, height)
      }
    }
    mix.fill(list, before, second, done, sky.data.eye.scale)
  }

  def write(list: VulkanCommandList, clouds: Clouds, viewpoint: Viewpoint, drift: CloudDrift, sky: SkyEnvironment, skyData: GpuUntypedAddress): GpuUntypedAddress = {
    val origin = viewpoint.origin
    if (sky.data ne clear) {
      clear = sky.data
      cloudy = sky.data.copy(mirrored = mix.mirrored.whole.textureArray, illuminance = mix.illuminance.whole.texture)
    }
    val isUp = first.isUp || second.isUp
    val near = if (isUp) nearFilled(list, viewpoint, drift, sky, skyData) else null
    val lift = Math.sin(sky.data.eye.dip)
    val written = list.write(CloudsSeen(skyData, isNone = 0, hasHigh = if (second.clouds.high.cover > 0) 1 else 0,
      cloudy = list.write(cloudy.nn).untyped, share = done.toFloat, isUp = if (isUp) 1 else 0,
      toLight = CloudLight.towards(sky), originHeight = origin.y.toFloat,
      shiftX = CloudField.wrapped(origin.x - drift.x, SkyNumbers.cloudTile), shiftZ = CloudField.wrapped(origin.z - drift.z, SkyNumbers.cloudTile),
      base = second.clouds.base.toFloat, thickness = second.clouds.thickness.toFloat,
      middle = if (near == null) second.clouds.middle.toFloat else 0, highBase = second.clouds.high.height.toFloat,
      shadow = mix.shadow.whole.texture, air = mix.air.whole.texture, mirrored = mix.mirrored.whole.textureArray, linear = linear, repeating = repeating, seen = (if (near == null) mix.seen else near.under).whole.textureArray,
      first = picture(before, near, viewpoint.position, origin, drift, lift), second = picture(second, near, viewpoint.position, origin, drift, lift),
      around = if (near == null) skyData else near.seen, under, lowest = if (near == null) 0 else (-lift).toFloat))
    written.untyped
  }

  override def close(): Unit = {
    nears.foreach(_.close())
    scope.close()
  }

  /** with what is near this viewpoint now, and `seen` that tells of it */
  private def nearFilled(list: VulkanCommandList, viewpoint: Viewpoint, drift: CloudDrift, sky: SkyEnvironment, skyData: GpuUntypedAddress): CloudsNear = {
    // a frame asks once for the scene, once for smoke, once for stars
    var i = 0
    while (i < asked) {
      if (nears(i).viewpoint eq viewpoint) return nears(i)
      i += 1
    }

    val origin = viewpoint.origin
    val position = viewpoint.position
    val reach = Math.max(before.reach, second.reach)
    val slices = nearFor(viewpoint)
    slices.turnTo(viewpoint)
    val scale = sky.data.eye.scale
    val seen = list.write(CloudsAround(slices.map(position, origin), slices.whole.whole.texture, slices.volume.whole.texture, reach.toFloat,
      farFrom = (0.55 * Math.min(before.reach, second.reach) - 150).toFloat,
      before.sphere(toKey(before, origin, drift)), second.sphere(toKey(second, origin, drift)), slices.around.whole.texture, scale,
      share = done.toFloat, linear, middle = second.clouds.middle.toFloat, originHeight = origin.y.toFloat))
    if (reach > 0) {
      val field = CloudField.write(list, second.clouds, position, drift, sky, skyData, origin.y, map, linear, repeating, scale, isUp = true)
      val left = list.write(CloudsLeftOut(slices.map(position, origin), toKey(before, origin, drift), before.reach.toFloat, toKey(second, origin, drift), second.reach.toFloat,
        reach.toFloat, share = done.toFloat))
      slices.fill(list, field, left, mix.air)
    }
    slices.fillMirrored(list, seen, skyData, mix.air, second.scale, scale)
    slices.viewpoint = viewpoint
    slices.seen = seen.untyped
    slices
  }

  private def nearFor(viewpoint: Viewpoint): CloudsNear = {
    asked += 1
    if (asked > nears.length) {
      nears += new CloudsNear(programs, new EyeField(viewpoint), detail)
      return nears.last
    }

    val made = nears(asked - 1)
    if (made.holdsFor(viewpoint)) return made

    made.close()
    nears(asked - 1) = new CloudsNear(programs, new EyeField(viewpoint), detail)
    nears(asked - 1)
  }

  private def toKey(key: CloudKey, origin: Pga3dPoint, drift: CloudDrift): Pga3dVector =
    Pga3dVector(origin.x - key.eye.x - (drift.x - key.drift.x), origin.y - key.eye.y, origin.z - key.eye.z - (drift.z - key.drift.z))

  private def begin(clouds: Clouds, drift: CloudDrift, sky: SkyEnvironment, forecast: Double): Unit = {
    // by numbers: this runs in few frames, and HotSpot leaves the vectors between on the heap
    val ahead = Pga3dPoint(
      x = eye.x + (eye.x - eyeBefore.x) * forecast,
      y = eye.y + (eye.y - eyeBefore.y) * forecast,
      z = eye.z + (eye.z - eyeBefore.z) * forecast)
    next.begin(clouds, ahead, drift, sky)
    eyeBefore = eye
    done = 0
  }

  /** @param lift the sine of how deep the horizon is
   *  @param near whose picture of all heaped clouds, for this eye and of now, takes the place of that of the key */
  private def picture(key: CloudKey, near: CloudsNear | Null, eye: Pga3dPoint, origin: Pga3dPoint, drift: CloudDrift, lift: Double): CloudPicture = {
    // numbers are chosen, not one of two new objects, which HotSpot would leave on the heap
    val isOfKey = near == null
    val low = if (near == null) key.low else near.mirrored
    val y = origin.y - key.eye.y
    CloudPicture(
      toKey = Pga3dVector(
        x = if (isOfKey) origin.x - key.eye.x - (drift.x - key.drift.x) else origin.x - eye.x,
        y = if (isOfKey) y else origin.y - eye.y + CloudsNear.pictured * lift,
        z = if (isOfKey) origin.z - key.eye.z - (drift.z - key.drift.z) else origin.z - eye.z),
      scale = if (isOfKey) key.scale else second.scale,
      toKeyHigh = Pga3dVector(origin.x - key.eye.x - (drift.highX - key.drift.highX), y, origin.z - key.eye.z - (drift.highZ - key.drift.highZ)),
      low.whole.texture, key.high.whole.texture, scaleHigh = key.scale)
  }
}


private[sky] object CloudsView {
  /** metres a viewpoint may go from one list to the next, before all is computed at once */
  private val near = 200.0
  /** m/s: what goes farther in a frame has leapt */
  private val fastest = 1000.0
  /** 3 degrees */
  private val sameSun = 0.9986
  private val usualStep = 1.0 / 60
  private val longestStep = 1.0 / 15
}
