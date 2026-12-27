package me.kright.prostor.sky

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.Illuminance
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.*

/** What pictures of clouds are computed from.
 *
 * @param sky         `SkyData` of a clear one
 * @param shiftX      from a place near the origin into the tile, as `shiftZ` and those of the thin layer
 * @param isUp        whether the lower half of directions is asked for too
 * @param toSun       of what shines on them, the sun or the moon
 * @param toLight     the same where it is seen now, not on the grid of the tables
 * @param sun         above the air
 * @param light       on the ground
 * @param share       of that light, which shadows are dimmed by too: that of the moon comes while dusk ends
 * @param scale       what cd/m² are multiplied by in the pictures
 * @param from        the eye */
private[sky] final case class CloudField(sky: GpuUntypedAddress, shiftX: Float, shiftZ: Float,
                                         highShiftX: Float, highShiftZ: Float, cover: Float, highCover: Float,
                                         base: Float, thickness: Float, highBase: Float, isUp: Int,
                                         toSun: Pga3dVector, highOpacity: Float,
                                         toLight: Pga3dVector, scale: Float,
                                         sun: Illuminance, map: GpuTexture,
                                         light: Illuminance, billows: GpuTextureArray,
                                         from: Pga3dVector, linear: GpuSampler,
                                         repeating: GpuSampler, share: Float, pad: Pad[8] = Pad()) derives GpuStruct


private[sky] object CloudField {
  /** what clouds are computed from, for an eye at a place */
  def write(list: VulkanCommandList, numbers: Clouds, eye: Pga3dPoint, drift: CloudDrift, sky: SkyEnvironment, skyData: GpuUntypedAddress, originHeight: Double, map: CloudMap,
            linear: GpuSampler, repeating: GpuSampler, scale: Float, isUp: Boolean): GpuAddress[CloudField] = {
    val (originX, originZ) = (Math.floor(eye.x), Math.floor(eye.z))
    val height = eye.y
    val ofMoon = CloudLight.moonShare(sky)
    val share = if (ofMoon == 0) 1.0 else ofMoon
    val body = CloudLight.bodyOf(sky)
    val light = CloudLight.onGround(sky)
    list.write(CloudField(skyData,
      shiftX = wrapped(originX - drift.x, SkyNumbers.cloudTile), shiftZ = wrapped(originZ - drift.z, SkyNumbers.cloudTile),
      highShiftX = wrapped(originX - drift.highX, SkyNumbers.cloudHighTile), highShiftZ = wrapped(originZ - drift.highZ, SkyNumbers.cloudHighTile),
      cover = numbers.cover.toFloat, highCover = numbers.high.cover.toFloat,
      base = numbers.base.toFloat, thickness = numbers.thickness.toFloat, highBase = numbers.high.height.toFloat, isUp = if (isUp) 1 else 0,
      toSun = body.towards, highOpacity = opacityAt(height, numbers.high.height - 1000, numbers.high.height),
      toLight = CloudLight.towards(sky), scale = scale, sun = body.illuminance * share, map = map.places.whole.texture,
      light = if (light == null) body.illuminance * 0 else light.illuminance * share, billows = map.billows.whole.textureArray,
      from = Pga3dVector(eye.x - originX, height - originHeight, eye.z - originZ), linear = linear, repeating = repeating, share = share.toFloat))
  }

  def wrapped(metres: Double, tile: Double): Float = (metres - Math.floor(metres / tile) * tile).toFloat

  /** the thin layer goes away while an eye rises to it */
  private def opacityAt(height: Double, from: Double, to: Double): Float = (1 - MathUtil.smoothStep((height - from) / (to - from))).toFloat
}
