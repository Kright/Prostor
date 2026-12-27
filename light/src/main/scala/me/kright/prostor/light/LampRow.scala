package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.GpuPlaces.{insideMetre, wholeMetres}
import me.kright.prostor.light.lamp.PackedAreas
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec2, IVec3}

/** A lamp as shaders read it; the piece `candela` knows what its last five fields mean.
 *
 * @param inside  the rest of the place after its whole `metres`
 * @param reach   where its light on things has come to nothing
 * @param lens    of what glows, by [[PackedAreas]], 0 for a lamp without a source to see
 * @param light   candela in the brightest direction
 * @param picture of the beam, by [[BeamPictures]]
 * @param turn    the rotor of its pose, 16 bits a number
 * @param beamX   of the cosine the slope, or 1 / the tangent of a window
 * @param beamY   what is added to it, or the same of the height */
final case class LampRow(metres: IVec3, reach: Float,
                         inside: Pga3dVector, lens: Int,
                         light: Pga3dVector, picture: Int,
                         turn: IVec2, beamX: Float, beamY: Float) derives GpuStruct, CanEqual


object LampRow {
  /** Written into a record it makes no object.
   *
   * @param picture `BeamPictures(lamp.beam)`
   * @param place   the lamp shines along its z axis; its scale is that of the lens
   * @param lens    what glows: [[me.kright.prostor.scene.Scene.lens]] tells it; `SeenArea.none` for a lamp without a source to see
   * @param factor  of its light, 0 when it is out */
  inline def of(lamp: Lamp, picture: Int, place: Placement, lens: SeenArea, factor: Double = 1): LampRow = {
    val origin = place.pose.origin
    val rotor = place.pose.toRotorUnsafe
    val candela = lamp.beam.candela * factor
    LampRow(
      metres = origin.wholeMetres,
      reach = lamp.reach.toFloat,
      inside = origin.insideMetre,
      lens = PackedAreas(lens.scaled(place.scale)),
      light = Pga3dVector(lamp.color.r * candela, lamp.color.g * candela, lamp.color.b * candela),
      picture = picture,
      turn = IVec2(snorms(rotor.s, rotor.xy), snorms(rotor.xz, rotor.yz)),
      beamX = lamp.beam.shaderX.toFloat,
      beamY = lamp.beam.shaderY.toFloat)
  }

  /** `unpackSnorm2x16` of GLSL gives them back */
  def snorms(low: Double, high: Double): Int = snorm(low) & 0xffff | snorm(high) << 16

  private def snorm(value: Double): Int = Math.round(Math.clamp(value, -1.0, 1.0) * 32767).toInt
}
