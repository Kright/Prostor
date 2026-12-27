package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.{GlslPiece, PackedBits}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, GpuTexture}

import scala.collection.immutable.ArraySeq

/** A material in the table of a scene. Coverage reads the first 48 bytes, colour and rays all.
 *
 * @param uvX the coordinate u of the maps is `dot(uvX, vec3(uv, 1))`, v the same with `uvY`
 * @param threshold of a cut-out
 * @param samplers made by [[MaterialRow.samplers]]
 * @param own the number of its parameters among those of its [[MaterialType]]
 * @param flags of [[MaterialFlag]], [[MaterialRow.specular]] and [[MaterialRow.diffuseRoughness]]
 * @param emission cd/m²
 * @param through  made by [[MaterialRow.ofGlass]], or by [[MaterialRow.ofThin]] with [[MaterialFlag.Thin]] */
final case class MaterialRow(uvX: Pga3dVector, opacity: Float,
                             uvY: Pga3dVector, threshold: Float,
                             baseColorMap: GpuTexture, samplers: Int, own: Int, flags: Int,
                             baseColor: LinearColor, metallic: Float,
                             emission: LinearColor, roughness: Float,
                             normalMap: GpuTexture, surfaceMap: GpuTexture, emissionMap: GpuTexture, through: Int) derives GpuStruct, CanEqual


object MaterialRow {
  val baseColorSampler: PackedBits = PackedBits("the sampler of a base colour", shift = 0, count = 8)
  val normalSampler: PackedBits = PackedBits("the sampler of a normal map", shift = 8, count = 8)
  val surfaceSampler: PackedBits = PackedBits("the sampler of a surface map", shift = 16, count = 8)
  val emissionSampler: PackedBits = PackedBits("the sampler of an emission map", shift = 24, count = 8)

  def samplers(baseColor: GpuSampler, normal: GpuSampler, surface: GpuSampler, emission: GpuSampler): Int = {
    baseColorSampler(baseColor.index) | normalSampler(normal.index) | surfaceSampler(surface.index) | emissionSampler(emission.index)
  }

  /** of `flags`, 255 of them is 1 */
  val specular: PackedBits = PackedBits("the weight of a reflection", shift = 16, count = 8)

  /** of `flags`, 255 of them is 1 */
  val diffuseRoughness: PackedBits = PackedBits("the roughness of a base", shift = 24, count = 8)

  /** glass has no colour of its own to let through, and what is thin is no glass: one number for both */
  def ofGlass(transmission: Double): Int = java.lang.Float.floatToRawIntBits(transmission.toFloat)

  /** The colour by its roots: a byte is fine enough for dark ones then. */
  def ofThin(share: Double, color: LinearColor): Int = {
    def byte(value: Double): Int = Math.round(255 * value).toInt
    byte(Math.sqrt(color.r)) | byte(Math.sqrt(color.g)) << 8 | byte(Math.sqrt(color.b)) << 16 | Math.clamp(byte(share), 1, 254) << 24
  }

  val glsl: GlslPiece = new GlslPiece("material_row", ArraySeq(GpuStruct[MaterialRow]),
    s"""// gives: bool hasBaseColorMap(MaterialRow row); bool hasEmissionMap(MaterialRow row); bool hasNormalMap(MaterialRow row)
       |// gives: bool hasSurfaceMap(MaterialRow row); bool isBlended(MaterialRow row); bool isCutOut(MaterialRow row)
       |// gives: int baseColorSamplerOf(MaterialRow row); int emissionSamplerOf(MaterialRow row); int normalSamplerOf(MaterialRow row)
       |// gives: int surfaceSamplerOf(MaterialRow row); float diffuseRoughnessOf(MaterialRow row); float specularOf(MaterialRow row)
       |// gives: float transmissionOf(MaterialRow row); vec4 throughOf(MaterialRow row); bool isThin(MaterialRow row)
       |// takes: table
       |int baseColorSamplerOf(MaterialRow row) { return ${baseColorSampler.glsl("row.samplers")}; }
       |int normalSamplerOf(MaterialRow row) { return ${normalSampler.glsl("row.samplers")}; }
       |int surfaceSamplerOf(MaterialRow row) { return ${surfaceSampler.glsl("row.samplers")}; }
       |int emissionSamplerOf(MaterialRow row) { return ${emissionSampler.glsl("row.samplers")}; }
       |float diffuseRoughnessOf(MaterialRow row) { return float(${diffuseRoughness.glsl("row.flags")}) / 255.0; }
       |float specularOf(MaterialRow row) { return float(${specular.glsl("row.flags")}) / 255.0; }
       |""".stripMargin +
      MaterialFlag.values.map(flag => s"bool ${flag.glsl}(MaterialRow row) { return (row.flags & ${flag.bit}) != 0; }\n").mkString +
      s"""float transmissionOf(MaterialRow row) { return ${MaterialFlag.Thin.glsl}(row) ? 0.0 : intBitsToFloat(row.through); }
         |// a: the share
         |vec4 throughOf(MaterialRow row) {
         |  if (!${MaterialFlag.Thin.glsl}(row)) return vec4(0.0);
         |  vec4 through = unpackUnorm4x8(uint(row.through));
         |  return vec4(through.rgb * through.rgb, through.a);
         |}
         |""".stripMargin)
}
