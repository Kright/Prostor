package me.kright.prostor.sky

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

/** Pictures and tables of clouds for one eye at one moment. They are computed by parts: [[work]] goes from 0 to 1. */
private[sky] final class CloudKey(programs: CloudPrograms, ofSky: SkyPrograms, map: CloudMap, detail: CloudsDetail)(using device: VulkanDevice) extends AutoCloseable {
  import CloudKey.*

  private val scope = new CloseableScope
  private val lowMips = new MipChain(table("low", TableSize(detail.side, detail.side), mips = 9))
  val low: VulkanImage = lowMips.image
  private val highMips = new MipChain(table("high", TableSize(detail.side / 2, detail.side / 2), mips = 8))
  val high: VulkanImage = highMips.image
  private val shadowSide = detail.side / 2
  private val shadowMips = new MipChain(table("shadow", TableSize(shadowSide, shadowSide), format = VulkanFormat.Rg8, mips = VulkanImageInfo.fullMipLevels(shadowSide, shadowSide)))
  private val shadow = shadowMips.image
  /** [[shadow]] by all of the disc of the light */
  val penumbra: VulkanImage = table("penumbra", TableSize(shadowSide, shadowSide), format = VulkanFormat.Rg8)
  /** both layers, before the air under them is known */
  private val raw = table("raw", TableSize(64, 64))
  val air: VulkanImage = table("air", SkyNumbers.cloudAir)
  /** the sky with clouds as the tables of [[EyeTables]] are made from it; the first layer is not used */
  private val seen = table("seen", SkyNumbers.seen, layers = 2)
  val mirrored: VulkanImage = table("mirrored", SkyNumbers.mirrored, layers = EyeTables.roughnesses.length)
  val illuminance: VulkanImage = table("illuminance", SkyNumbers.illuminance)

  private val mirroredTargets = EyeTables.layersOf(mirrored)
  val mirroredLayers: Array[GpuTexture] = Array.tabulate(mirrored.arrayLayers)(i => mirrored.view(layers = i to i).texture)
  private val lowTarget = low.view(mips = 0 to 0)
  private val highTarget = high.view(mips = 0 to 0)
  private val shadowTarget = shadow.view(mips = 0 to 0)
  private val seenTarget = seen.view(layers = 1 to 1)
  val seenTexture: GpuTexture = seenTarget.texture
  /** made for the first eye that is near clouds or over them, and kept */
  private var up: CloudKeyUp | Null = null
  private val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
  private val repeating = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear))

  private var done = 0.0
  private var numbers = Clouds.none
  private var toSun = Pga3dVector(0, 1, 0)
  var eye: Pga3dPoint = Pga3dPoint(0, 0, 0)
  /** how far the wind had carried them */
  val drift = new CloudDrift
  /** of cd/m² in [[low]], [[high]] and [[air]] */
  var scale = 1f
  /** in the tables: `seen`, [[mirrored]] and [[illuminance]] */
  var tableScale = 1f

  def clouds: Clouds = numbers

  /** whether it is one for an eye that is near clouds or over them */
  def isUp: Boolean = eye.y > numbers.base - CloudsNear.below

  /** m, up to where clouds are left out of the pictures */
  def reach: Double = CloudsNear.reachAt(eye.y, numbers.base, numbers.base + numbers.thickness)

  def sphere(toKey: Pga3dVector): CloudSphere = {
    val more = if (isUp) up else null
    if (more == null) return CloudSphere(toKey, 0, low.whole.texture, low.whole.texture, low.whole.texture, low.whole.texture, scale, isUp = 0)
    CloudSphere(toKey, reach.toFloat, low.whole.texture, more.lower.whole.texture, more.metres.whole.texture, more.metresLower.whole.texture, scale, isUp = 1)
  }

  def sun: Pga3dVector = toSun

  /** where the eye is expected in the middle of the time the pictures are shown */
  def begin(clouds: Clouds, eye: Pga3dPoint, drift: CloudDrift, sky: SkyEnvironment): Unit = {
    numbers = clouds
    this.eye = eye
    this.drift.set(drift)
    toSun = sky.heavens.sun
    scale = sky.data.eye.scale
    done = 0
  }

  /** goes on to a share of the whole work */
  def work(list: VulkanCommandList, to: Double, sky: SkyEnvironment, skyData: GpuUntypedAddress, originHeight: Double): Unit = {
    if (to <= done) return

    val field = CloudField.write(list, numbers, eye, drift, sky, skyData, originHeight, map, linear, repeating, scale, isUp)
    if (isUp && up == null) up = scope(new CloudKeyUp(detail))
    shadowRows(list, field, rowsAt(done, 0, shadowEnd, shadowSide / 8), rowsAt(to, 0, shadowEnd, shadowSide / 8))
    if (isAt(0.13, to)) {
      shadowMips.fill(list)
      small(list, field)
    }
    if (isAt(0.15, to)) underClouds(list, field)
    penumbraRows(list, field, sky, rowsAt(done, lowBegin, lowEnd, shadowSide / 8), rowsAt(to, lowBegin, lowEnd, shadowSide / 8))
    val more = if (isUp) up else null
    if (more != null) {
      val middle = (lowBegin + lowEnd) / 2
      rows(list, field, lowTarget, more.metres.whole, isLower = false, rowsAt(done, lowBegin, middle, detail.side / 8), rowsAt(to, lowBegin, middle, detail.side / 8))
      rows(list, field, more.lowerTarget, more.metresLower.whole, isLower = true, rowsAt(done, middle, lowEnd, detail.side / 8), rowsAt(to, middle, lowEnd, detail.side / 8))
      if (isAt(0.92, to)) more.lowerMips.fill(list)
      if (isAt(0.93, to)) smallOnes(list, field, more)
    } else {
      rows(list, field, lowTarget, null, isLower = false, rowsAt(done, lowBegin, lowEnd, detail.side / 8), rowsAt(to, lowBegin, lowEnd, detail.side / 8))
    }
    if (isAt(0.92, to)) lowMips.fill(list)
    if (isAt(0.94, to)) highLayer(list, field)
    if (isAt(0.96, to)) whole(list, field, sky)
    if (isAt(0.98, to)) rough(list, sky)
    if (isAt(1.0, to)) lux(list, sky)
    done = to
  }

  override def close(): Unit = scope.close()

  private def isAt(moment: Double, to: Double): Boolean = done < moment && to >= moment

  private def shadowRows(list: VulkanCommandList, field: GpuAddress[CloudField], from: Int, to: Int): Unit = if (to > from) {
    list.writes(shadowTarget).compute("clouds/shadow") { compute =>
      compute.bind(programs.shadow)
      compute.push(CloudShadowPush(field, shadowTarget.storage, firstRow = from * 8))
      compute.dispatch(shadowSide / 8, to - from, 1)
    }
  }

  private def penumbraRows(list: VulkanCommandList, field: GpuAddress[CloudField], sky: SkyEnvironment, from: Int, to: Int): Unit = if (to > from) {
    list.writes(penumbra.whole).compute("clouds/penumbra") { compute =>
      compute.bind(programs.penumbra)
      compute.push(CloudPenumbraPush(field, penumbra.whole.storage, shadow.whole.texture, CloudLight.bodyOf(sky).radius, firstRow = from * 8))
      compute.dispatch(shadowSide / 8, to - from, 1)
    }
  }

  private def small(list: VulkanCommandList, field: GpuAddress[CloudField]): Unit = list.writes(raw.whole).compute("clouds/raw") { compute =>
    compute.bind(programs.raw)
    compute.push(CloudRawPush(field, raw.whole.storage))
    SkyPrograms.dispatch(compute, raw.info.width, raw.info.height)
  }

  private def underClouds(list: VulkanCommandList, field: GpuAddress[CloudField]): Unit = list.writes(air.whole).compute("clouds/air") { compute =>
    compute.bind(programs.air)
    compute.push(CloudAirPush(field, air.whole.storage, raw.whole.texture, shadow.whole.texture))
    compute.dispatch(1, 1, 1)
  }

  private def rows(list: VulkanCommandList, field: GpuAddress[CloudField], target: VulkanImageView, metres: VulkanImageView | Null, isLower: Boolean, from: Int, to: Int): Unit = {
    if (to <= from) return

    list.writes(target)
    if (metres != null) list.writes(metres)
    list.compute("clouds/low") { compute =>
      compute.bind(programs.panorama)
      compute.push(CloudPanoramaPush(field, target.storage, air.whole.texture, firstRow = from * 8, detail.steps, if (metres == null) target.storage else metres.storage,
        hasMetres = if (metres == null) 0 else 1, isLower = if (isLower) 1 else 0, reach.toFloat))
      compute.dispatch(target.width / 8, to - from, 1)
    }
  }

  private def smallOnes(list: VulkanCommandList, field: GpuAddress[CloudField], more: CloudKeyUp): Unit = {
    list.writes(more.small.whole).writes(more.smallLower.whole).compute("clouds/small") { compute =>
      compute.bind(programs.panorama)
      def go(target: VulkanImage, isLower: Int): Unit = {
        compute.push(CloudPanoramaPush(field, target.whole.storage, air.whole.texture, firstRow = 0, steps = 48, target.whole.storage, hasMetres = 0, isLower, reach = 0))
        SkyPrograms.dispatch(compute, target.info.width, target.info.height)
      }
      go(more.small, isLower = 0)
      go(more.smallLower, isLower = 1)
    }
  }

  private def highLayer(list: VulkanCommandList, field: GpuAddress[CloudField]): Unit = {
    list.writes(highTarget).compute("clouds/high") { compute =>
      compute.bind(programs.high)
      compute.push(CloudHighPush(field, highTarget.storage))
      SkyPrograms.dispatch(compute, highTarget.width, highTarget.height)
    }
    highMips.fill(list)
  }

  private def whole(list: VulkanCommandList, field: GpuAddress[CloudField], sky: SkyEnvironment): Unit = {
    tableScale = sky.data.eye.scale
    list.writes(seenTarget).compute("clouds/seen") { compute =>
      compute.bind(programs.seen)
      val more = if (isUp) up else null
      val (upper, lower) = if (more == null) (low, low) else (more.small, more.smallLower)
      compute.push(CloudSeenPush(field, seenTarget.storage, upper.whole.texture, high.whole.texture, air.whole.texture, lower.whole.texture))
      SkyPrograms.dispatch(compute, seen.info.width, seen.info.height)
    }
  }

  private def rough(list: VulkanCommandList, sky: SkyEnvironment): Unit = {
    EyeTables.fillMirrored(list, ofSky, list.write(sky.data.eye), seen, mirrored, mirroredTargets, "clouds/mirrored")
  }

  private def lux(list: VulkanCommandList, sky: SkyEnvironment): Unit = {
    EyeTables.fillIlluminance(list, ofSky, list.write(sky.data.eye), seen, illuminance, "clouds/illuminance")
  }

  private def table(name: String, size: TableSize, layers: Int = 0, format: VulkanFormat = VulkanFormat.Rgba16Float, mips: Int = 1): VulkanImage = {
    scope.addOrCloseScope(SkyPrograms.table(s"clouds/$name", size, layers, format, mips))
  }
}


private[sky] object CloudKey {
  private val shadowEnd = 0.12
  private val lowBegin = 0.15
  private val lowEnd = 0.91

  /** which of `rows` are done at a share of all the work */
  private def rowsAt(work: Double, begin: Double, end: Double, rows: Int): Int = {
    Math.clamp(Math.ceil((work - begin) / (end - begin) * rows).toLong, 0, rows)
  }
}
