package me.kright.prostor.sky

import me.kright.prostor.view.{EnvironmentGlsl, ViewGlsl}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders of clouds. The numbers of their look are together in `cloud_look`. */
object CloudGlsl {
  private val clear = EnvironmentGlsl.renamed(SkyGlsl.sky, "clear")
  private val noise = piece("cloud_noise", ArraySeq.empty)
  private val look = piece("cloud_look", ArraySeq.empty)
  private val ways = piece("cloud_ways", ArraySeq.empty, SkyGlsl.air)
  private val shape = piece("cloud_shape", ArraySeq(GpuStruct[CloudField]), look, SkyNumbers.glsl, ViewGlsl.table)
  private val march = piece("cloud_march", ArraySeq.empty, clear ++ ArraySeq(look, shape, ways)*)
  private val air = piece("cloud_air", ArraySeq.empty, clear*)

  private val around = piece("cloud_around", ArraySeq(GpuStruct[CloudsAround], GpuStruct[CloudsLeftOut]), ways, SkyNumbers.glsl, ViewGlsl.eyeSlices, ViewGlsl.table)

  /** the functions of the environment */
  val sky: GlslPiece = piece("cloudy_sky", ArraySeq(GpuStruct[CloudsSeen]), clear ++ ArraySeq(look, ways, air, around)*)

  private[sky] val billows = SkyGlsl.shader("cloud_billows.comp", GpuStruct[CloudBillowsPush], noise, ViewGlsl.table)
  private[sky] val map = SkyGlsl.shader("cloud_map.comp", GpuStruct[CloudMapPush], noise, ViewGlsl.table)
  private[sky] val shadow = SkyGlsl.shader("cloud_shadow.comp", GpuStruct[CloudShadowPush], shape, SkyNumbers.glsl)
  private[sky] val penumbra = SkyGlsl.shader("cloud_penumbra.comp", GpuStruct[CloudPenumbraPush], clear ++ ArraySeq(shape, ways, SkyNumbers.glsl)*)
  private[sky] val raw = SkyGlsl.shader("cloud_raw.comp", GpuStruct[CloudRawPush], march)
  private[sky] val airUnder = SkyGlsl.shader("cloud_air.comp", GpuStruct[CloudAirPush], march, SkyNumbers.glsl)
  private[sky] val panorama = SkyGlsl.shader("cloud_panorama.comp", GpuStruct[CloudPanoramaPush], march, air)
  private[sky] val high = SkyGlsl.shader("cloud_high.comp", GpuStruct[CloudHighPush], march)
  private[sky] val near = SkyGlsl.shader("cloud_near.comp", GpuStruct[CloudNearPush], march, air, around)
  private[sky] val mirrored = SkyGlsl.shader("cloud_mirrored.comp", GpuStruct[CloudMirroredPush], air, around)
  private[sky] val seen = SkyGlsl.shader("cloud_seen.comp", GpuStruct[CloudSeenPush], march, air)
  private[sky] val mix = SkyGlsl.shader("cloud_mix.comp", GpuStruct[CloudMixPush], ViewGlsl.table)

  /** all that compute pictures of them; [[sky]] stands on what they do */
  val shaders: ArraySeq[GlslPiece] = ArraySeq(billows, map, shadow, penumbra, raw, airUnder, panorama, high, near, mirrored, seen, mix)

  private def piece(name: String, structs: ArraySeq[GpuStruct[?]], uses: GlslPiece*): GlslPiece = SkyGlsl.piece(name, structs, uses*)
}
