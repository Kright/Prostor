package me.kright.prostor.sky

import me.kright.arrayview.ArrayView2d
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dRotor
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuSampler

import java.lang.Float.floatToFloat16
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_SHORT

/** Makes the [[SkyFace]] of a frame, which is the same one while nothing of it changes, and keeps the map of the moon on the device. */
private[sky] final class MoonFaces(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val trilinear: GpuSampler = device.samplers(VulkanSamplerInfo(VulkanFilter.Trilinear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
  private var ofImage = MoonMap.even
  private var image = scope(MoonFaces.imageOf(ofImage.brightness))

  private var heavens: Heavens | Null = null
  private var stars: FlatArray[Star] = StarPoints.none
  private var starlight = PerChannel.zero
  private var pixel = 0.0
  private var moonRadius = 0.0
  private var hasDiscs = true
  private var made: SkyFace | Null = null

  def of(heavens: Heavens, map: MoonMap, stars: FlatArray[Star], planet: Planet, pixelAngle: Double, hasDiscs: Boolean): SkyFace = {
    // wider than the moon it would be no edge
    val pixel = Math.min(pixelAngle, planet.moonRadius / 4)
    val known = made
    if (known != null && (heavens eq this.heavens) && (map eq ofImage) && (stars eq this.stars) && pixel == this.pixel &&
      planet.moonRadius == moonRadius && hasDiscs == this.hasDiscs) return known

    if (map ne ofImage) load(map)
    if (stars ne this.stars) {
      this.stars = stars
      starlight = MoonFaces.meanOf(stars)
    }
    this.heavens = heavens
    this.pixel = pixel
    moonRadius = planet.moonRadius
    this.hasDiscs = hasDiscs
    val face = faceOf(heavens, planet)
    made = face
    face
  }

  override def close(): Unit = scope.close()

  private def faceOf(heavens: Heavens, planet: Planet): SkyFace = {
    val moon = heavens.moon
    SkyFace(
      toMoon = if (moon == null) Pga3dRotor.id else moon.turn.reverse,
      // by day it is nothing
      starlight = if (heavens.sun.y > 0) PerChannel.zero else starlight, pixel = pixel.toFloat,
      map = image.whole.texture, trilinear = trilinear,
      mip = Math.max(0.0, Math.log(pixel / planet.moonRadius * image.info.width / (2 * MoonMap.halfWidth)) / Math.log(2)).toFloat,
      hasDiscs = if (hasDiscs) 1 else 0)
  }

  private def load(map: MoonMap): Unit = {
    val before = image
    image = scope(MoonFaces.imageOf(map.brightness))
    ofImage = map
    scope.detach(before)
    before.close()
  }
}


private object MoonFaces {
  /** cd/m² if their light came from all of the sky */
  private def meanOf(stars: FlatArray[Star]): PerChannel = {
    var sum = PerChannel.zero
    for (star <- stars) sum += PerChannel(star.light)
    sum * (1 / (4 * Math.PI))
  }

  private def imageOf(brightness: ArrayView2d[Float])(using device: VulkanDevice): VulkanImage = {
    val side = brightness.shape0
    val image = new VulkanImage(VulkanImageInfo("sky/moon", VulkanFormat.R16Float, side, side, mipLevels = VulkanImageInfo.fullMipLevels(side, side)))
    for (mip <- 0 until image.info.mipLevels) {
      device.uploads.writeImage(image, mip)(write(brightness, 1 << mip, image.info.widthAt(mip), _))
    }
    image
  }

  /** Each texel the mean of `size` by `size`: equal parts of the map are equal parts of the moon. */
  private def write(brightness: ArrayView2d[Float], size: Int, side: Int, to: MemorySegment): Unit = {
    for (row <- 0 until side; column <- 0 until side) {
      var sum = 0.0
      for (y <- row * size until (row + 1) * size; x <- column * size until (column + 1) * size) sum += brightness(y, x)
      to.setAtIndex(JAVA_SHORT, row * side + column, floatToFloat16((sum / (size * size)).toFloat))
    }
  }
}
