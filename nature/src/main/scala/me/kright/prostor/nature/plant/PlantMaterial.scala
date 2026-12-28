package me.kright.prostor.nature.plant

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.{NatureGlsl, PlantHabit, PlantKind}
import me.kright.prostor.nature.scatter.Thinning
import me.kright.prostor.scene.{MaterialType, SceneGlsl, VertexMovement}
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.vulkan.struct.GpuAddress

import java.awt.image.BufferedImage
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** how a plant is drawn */
private[nature] object PlantMaterial {
  private val atlas =
    s"""const float viewColumns = ${PlantAtlas.columns}.0;
       |const float viewRows = ${PlantAtlas.rows}.0;
       |const float viewsTo = ${PlantAtlas.viewsTo};
       |const float leavesFrom = ${PlantAtlas.leavesFrom};
       |const float viewRise = ${PlantAtlas.rise};
       |""".stripMargin
  private val facing = new GlslPiece("plant_facing", ArraySeq.empty, text("plant_facing.glsl"), SceneGlsl.push, ViewGlsl.views)

  /** some more than a twig goes in a storm, for a far plant is drawn larger than it is */
  private val movement = VertexMovement(atlas + text("plant_moved.glsl"), reach = 2.5, movesShadow = false)

  val materialType: MaterialType[PlantOwn] =
    MaterialType("plant", atlas + text("plant_surface.glsl"), movement, uses = ArraySeq(facing, NatureGlsl.wind, NatureGlsl.underCrowns, Thinning.glsl)) { (slot, _) =>
      PlantOwn(GpuAddress(0), GpuAddress(0), GpuAddress(0), slot.numbers("middle").toFloat, slot.numbers("halfWidth").toFloat, slot.numbers("halfHeight").toFloat, slot.numbers("thicker").toFloat, slot.numbers("through").toFloat, slot.numbers("crownFrom").toFloat, isBlown = 0, isThinned = 0, isShaded = 0)
    }

  def of(kind: PlantKind, painted: PlantPainter, views: PlantViews)(using Arena): Material = {
    val isBare = kind.habit == PlantHabit.Bare
    val numbers = Map("middle" -> views.middle, "halfWidth" -> views.halfWidth, "halfHeight" -> views.halfHeight, "thicker" -> (if (isBare) -0.18 else 0.45), "through" -> (if (isBare) 0.0 else 0.45),
      "crownFrom" -> kind.crownFrom * kind.height)
    Material(kind.name, MaterialState.CutOut(0.5), doubleSided = true, roughness = 0.75, specular = 0.2, baseColorMap = texture(s"${kind.name}/colors", painted.colors), normalMap = texture(s"${kind.name}/normals", painted.normals),
      diffuseTransmission = 0.25, diffuseTransmissionColor = LinearColor(0.95, 1, 0.5),
      slot = MaterialSlot("plant", numbers, Map.empty))
  }

  private def texture(name: String, image: BufferedImage)(using Arena): Texture =
    new Texture(RawImage(name, image.getWidth, image.getHeight)(image.getRGB(_, _)), Wrap.Clamp, Wrap.Clamp, smooth = true)

  private def text(file: String): String = GlslPiece.resource(NatureGlsl.getClass, file)
}
