package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.{NatureGlsl, PlantHabit, PlantKind}
import me.kright.prostor.nature.scatter.Thinning
import me.kright.prostor.scene.{MaterialType, SceneGlsl, VertexMovement}
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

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

  private val eye = new GlslPiece("plants_eye", ArraySeq(GpuStruct[PlantsEyeView]), "")

  /** some more than a twig goes in a storm, for a far plant is drawn larger than it is */
  private val movement = VertexMovement(atlas + PlantWays.glsl + text("plant_moved.glsl"), reach = 2.5, movesShadow = false)

  val materialType: MaterialType[PlantOwn] =
    MaterialType("plant", atlas + text("plant_surface.glsl"), movement, uses = ArraySeq(facing, NatureGlsl.wind, NatureGlsl.underCrowns, Thinning.glsl, eye)) { (slot, _) =>
      def number(name: String): Float = slot.numbers(name).toFloat

      PlantOwn(GpuAddress(0), GpuAddress(0), GpuAddress(0), GpuAddress(0), Pga3dVector(slot.numbers("ballX"), slot.numbers("ballY"), slot.numbers("ballZ")), number("ballRadius"),
        number("middle"), number("halfWidth"), number("halfHeight"), number("thicker"), number("through"), number("crownFrom"), number("ofLeaves"), number("ofWood"),
        number("second"), number("third"), number("fourth"), isFollowed = 0, isBlown = 0, isThinned = 0, isShaded = 0)
    }

  /** @param mesh in all its versions */
  def of(kind: PlantKind, painted: PlantPainter, views: PlantViews, mesh: Mesh, ways: PlantWays)(using Arena): Material = {
    val ofLeaves = if (kind.habit == PlantHabit.Bare) 0.0 else 0.45
    val ball = mesh.sphere
    val numbers = Map("middle" -> views.middle, "halfWidth" -> views.halfWidth, "halfHeight" -> views.halfHeight, "thicker" -> ofLeaves, "through" -> ofLeaves,
      "crownFrom" -> kind.crownFrom * kind.height, "ballX" -> ball.center.x, "ballY" -> ball.center.y, "ballZ" -> ball.center.z, "ballRadius" -> ball.r, "ofLeaves" -> ways.ofLeaves, "ofWood" -> ways.ofWood,
      "second" -> mesh.lods(1).error, "third" -> mesh.lods(2).error, "fourth" -> mesh.lods(3).error)
    Material(kind.name, MaterialState.CutOut(0.5), doubleSided = true, roughness = 0.75, specular = 0.2, baseColorMap = texture(s"${kind.name}/colors", painted.colors), normalMap = texture(s"${kind.name}/normals", painted.normals),
      diffuseTransmission = 0.25, diffuseTransmissionColor = LinearColor(0.95, 1, 0.5),
      slot = MaterialSlot("plant", numbers, Map.empty))
  }

  private def texture(name: String, image: BufferedImage)(using Arena): Texture =
    new Texture(RawImage(name, image.getWidth, image.getHeight)(image.getRGB(_, _)), Wrap.Clamp, Wrap.Clamp, smooth = true)

  private def text(file: String): String = GlslPiece.resource(NatureGlsl.getClass, file)
}
