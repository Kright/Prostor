package me.kright.prostor.bench.world

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Surfaces that many tiles have: their images are prepared once, and each is one file.
 *
 * @param side texels of an image */
final class SharedMaterials(side: Int, compress: Boolean, executor: Executor)(using Arena) {
  private val prepared: ArraySeq[Material] = {
    val random = new Random(77)
    val walls = ArraySeq.tabulate(24)(i => SharedMaterials.painted(s"wall $i", if (i % 2 == 0) PaintedKind.Bricks else PaintedKind.Plaster, side, random, metres = 4))
    val roofs = ArraySeq.tabulate(6)(i => SharedMaterials.painted(s"roof $i", PaintedKind.Bricks, side, random, metres = 5))
    val asphalt = SharedMaterials.painted("asphalt", PaintedKind.Ground, side, random, metres = 6, isGrey = true)
    val box = SolidMesh.box("sample", Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 1, 1)))
    val samples = (walls ++ roofs :+ asphalt).map(MeshPart(box, _))
    ModelImport.prepare(new Model(Node("materials", Placement.id, samples, ArraySeq.empty), ArraySeq.empty), executor, ImportSettings(compress)).root.parts.map(_.material)
  }

  val walls: ArraySeq[Material] = prepared.take(24)
  val roofs: ArraySeq[Material] = prepared.slice(24, 30)
  val asphalt: Material = prepared(30)
  val trim: Material = Material("trim", baseColor = LinearColor(0.7, 0.68, 0.62), roughness = 0.7)
  val pane: Material = Material("pane", baseColor = LinearColor(0.02, 0.025, 0.03), roughness = 0.08)
}


object SharedMaterials {
  /** @param metres that the image covers */
  def painted(name: String, kind: PaintedKind, side: Int, random: Random, metres: Double, isGrey: Boolean = false, hasNormals: Boolean = true)(using Arena): Material = {
    def channel(): Double = random.between(0.25, 0.85)

    val grey = random.between(0.35, 0.5)
    val high = if (isGrey) LinearColor(grey, grey, grey * 1.02) else kind match {
      case PaintedKind.Ground => LinearColor(random.between(0.3, 0.55), random.between(0.4, 0.6), random.between(0.15, 0.3))
      case _ => LinearColor(channel(), channel(), channel())
    }
    val low = LinearColor(high.r * random.between(0.3, 0.7), high.g * random.between(0.3, 0.7), high.b * random.between(0.3, 0.7))
    val image = new PaintedImage(name, kind, side, random.nextLong(), low, high)
    Material(name, roughness = random.between(0.6, 0.95), baseColorMap = image.color, normalMap = if (hasNormals) image.normals(steepness = 0.5) else null,
      uv = UvTransform(scale = Uv(1 / metres, 1 / metres)))
  }
}
