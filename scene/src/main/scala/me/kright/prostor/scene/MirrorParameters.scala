package me.kright.prostor.scene

import me.kright.prostor.scene.mirror.SeenGlass
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

/** How the glasses of a [[MirrorMaterial]] are bent, for a program that does it as it runs: `scene.change(own, own.value.copy(radiusUp = 0.9f))` over
 * `own = model.parameters("door mirror", scene.mirrors.materialType)`.
 *
 * @param glasses      those of the scene
 * @param radiusAcross metres, along the width; `NaN` as the normals of the mesh say
 * @param radiusUp     along the height */
final case class MirrorParameters(glasses: GpuAddress[SeenGlass], radiusAcross: Float, radiusUp: Float) derives GpuStruct {
  require(!(radiusAcross <= 0) && !(radiusUp <= 0),
    s"a mirror of the radii $radiusAcross and $radiusUp m: above 0 it is convex, MirrorMaterial.flat is flat, hollow ones are not drawn")

  /** @param shape in the world, bent as its mesh
   *  @return with radii of its own it has an aim, for by its mesh a ray would not know them */
  private[scene] def bent(shape: MirrorShape): MirrorShape = {
    if (radiusAcross.isNaN && radiusUp.isNaN) shape
    else shape.copy(
      bendRight = if (radiusAcross.isNaN) shape.bendRight else shape.rectangle.halfRight / radiusAcross,
      bendUp = if (radiusUp.isNaN) shape.bendUp else shape.rectangle.halfUp / radiusUp,
      aim = if (shape.aim == null) MirrorAim.straight else shape.aim)
  }
}
