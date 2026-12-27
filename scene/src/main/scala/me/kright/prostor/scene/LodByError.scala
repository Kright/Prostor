package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.cull.ErrorBound
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** The last version whose error is under `pixels` of the finest display. Both numbers may be set between two frames; [[write]] refuses wrong ones.
 *
 * @param band the switch to a version goes on while the distance grows by this share, softly: the two share the samples of a pixel.
 *             0 for a switch at once, in one frame, as it always is with one sample a pixel */
final class LodByError(var pixels: Double, var band: Double = 0.01) extends LodRule[ErrorBound] {
  override val glsl: GlslPiece = LodByError.glsl
  override val own: GpuStruct[ErrorBound] = GpuStruct[ErrorBound]

  override def write(list: VulkanCommandList): GpuAddress[ErrorBound] = {
    // `require` would allocate its message in each frame
    if (!(pixels > 0 && pixels < Double.PositiveInfinity)) throw new IllegalArgumentException(s"pixels of a LodByError are above 0, not $pixels")
    if (!(band >= 0 && band < Double.PositiveInfinity)) throw new IllegalArgumentException(s"the band of a LodByError is 0 or more, not $band")
    list.write(ErrorBound(pixels.toFloat, band.toFloat))
  }
}


object LodByError {
  private val glsl: GlslPiece = new GlslPiece("lod_by_error", ArraySeq(GpuStruct[ErrorBound]),
    """// gives: float version(LodObject object, ErrorBound own)
      |// takes: lod_object
      |float version(LodObject object, ErrorBound own) {
      |  float allowed = object.distance * object.pixelAngle * own.pixels;
      |  for (int i = 0; ; i++) {
      |    float error = errorOf(object, i + 1);
      |    float over = allowed - error;
      |    float whole = error * own.band;
      |    if (!(over >= whole)) return float(i) + (over > 0.0 ? over / whole : 0.0);
      |  }
      |}
      |""".stripMargin, LodRule.glsl)
}
