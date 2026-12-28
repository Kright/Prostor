package me.kright.prostor.nature.water

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.{NatureGlsl, WaterLook}
import me.kright.prostor.scene.{LevelMirror, MaterialType}
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** how a sea is drawn */
private[nature] object WaterMaterial {
  val materialType: MaterialType[WaterOwn] =
    MaterialType("water", GlslPiece.resource(NatureGlsl.getClass, "water_surface.glsl"),
      uses = ArraySeq(NatureGlsl.ground, NatureGlsl.wind, NatureGlsl.kinds, NatureGlsl.pictures, new GlslPiece("water_frame", ArraySeq(GpuStruct[WaterFrame]), "", LevelMirror.glsl), ViewGlsl.brdf)) { (_, maps) =>
      WaterOwn(GpuAddress(0), maps("sand"), maps("noise"))
    }

  /** what a ray sees of it is the colour of the deep */
  def of(look: WaterLook, sand: Texture, noise: Texture): Material = Material("water", baseColor = look.deep, roughness = 0.2,
    slot = MaterialSlot("water", Map.empty, Map("sand" -> SlotMap(sand, MapRole.Data), "noise" -> SlotMap(noise, MapRole.Data))))
}
