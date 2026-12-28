package me.kright.prostor.nature.stone

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.ground.PictureMaker
import me.kright.prostor.nature.scatter.Thinning
import me.kright.prostor.nature.{GroundLook, NatureGlsl, StonesLook}
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.vulkan.struct.GpuAddress

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** how a stone is drawn */
private[nature] object StoneMaterial {
  private val rock = GroundLook.usual.rock
  private val movement = VertexMovement(text("stone_moved.glsl"), reach = 1.5, movesShadow = false)

  val materialType: MaterialType[StoneOwn] =
    MaterialType("stone", text("stone_surface.glsl"), movement, uses = ArraySeq(Thinning.glsl, NatureGlsl.underCrowns)) { (_, maps) =>
      StoneOwn(GpuAddress(0), GpuAddress(0), rock, isThinned = 0, StonesLook().moss, isShaded = 0, maps("rock"))
    }

  def make(using Arena): Material =
    Material("stone", baseColor = rock, roughness = 0.9, diffuseRoughness = 0.7, slot = MaterialSlot("stone", Map.empty, Map("rock" -> SlotMap(PictureMaker.rock, MapRole.Data))))

  private def text(file: String): String = GlslPiece.resource(NatureGlsl.getClass, file)
}
