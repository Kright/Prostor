package me.kright.prostor.nature.grass

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.ground.{RoadPaint, WindowImages}
import me.kright.prostor.nature.{NatureGlsl, Noise, RoadLine}
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** how blades and tufts are drawn */
private[nature] object GrassMaterial {
  /** metres a blade is from where its square has it: a slope of 40 degrees over half of the square, and its height */
  private inline val reach = 3.0

  private def numbers: String =
    s"""const float grassSide = ${GrassSquares.side};
       |const float grassWide = ${GrassThinning.wide};
       |const float grassNarrowest = ${GrassThinning.narrowest};
       |const float grassPower = ${GrassThinning.power};
       |const float grassFading = ${GrassThinning.fading};
       |const float grassSlope = ${GrassThinning.slope};
       |const float grassReach = $reach;
       |const float cardWide = ${GrassCards.wide};
       |const float cardMetres = ${GrassCards.metres};
       |const int grassStem = ${GrassMesh.stem};
       |const int grassHead = ${GrassMesh.head};
       |const float roadRut = ${RoadLine.rut};
       |const int roadRuts = ${RoadPaint.Ruts.code};
       |""".stripMargin

  val materialType: MaterialType[GrassOwn] =
    MaterialType("grass", numbers + text("grass_surface.glsl"), VertexMovement(numbers + text("grass_moved.glsl"), reach, movesShadow = false),
      uses = ArraySeq(NatureGlsl.ground, NatureGlsl.wind, NatureGlsl.kinds, new GlslPiece("grass_frame", ArraySeq(GpuStruct[GrassFrame]), ""))) { (slot, maps) =>
      GrassOwn(GpuAddress(0), maps("noise"), slot.numbers("cards").toInt)
    }

  def of(isCards: Boolean)(using Arena): Material = Material("grass", if (isCards) MaterialState.CutOut(0.5) else MaterialState.Opaque, doubleSided = true, roughness = 0.9, diffuseRoughness = 0.9,
    specular = 0.35, diffuseTransmission = 0.5, diffuseTransmissionColor = LinearColor(0.92, 1, 0.38), baseColorMap = if (isCards) GrassCards.picture else null,
    slot = MaterialSlot("grass", Map("cards" -> (if (isCards) 1.0 else 0.0)), Map("noise" -> SlotMap(Noise.texture, MapRole.Data))))

  private def text(file: String): String = GlslPiece.resource(NatureGlsl.getClass, file)
}
