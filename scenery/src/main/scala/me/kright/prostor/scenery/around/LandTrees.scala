package me.kright.prostor.scenery.around

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.region.GroundPoint
import me.kright.prostor.region.surface.Sheet
import me.kright.prostor.scenery.WideSquare
import me.kright.prostor.scenery.green.{Standings, TreeKinds}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Crowns of trees for who is a kilometre away: 12 corners each, all of a square of the land in one mesh; from farther away five triangles each. */
object LandTrees {
  val material: Material = Material("land trees", baseColor = LinearColor.white, roughness = 0.9, diffuseRoughness = 0.7, specular = 0.3)

  def of(wide: WideSquare, isDry: Boolean): ArraySeq[PartThing] = {
    import wide.square.{middleX, middleZ, side}
    if (wide.hasCells || side > LandPlanting.farthest || wide.planting.trees.size == 0) ArraySeq.empty
    else if (wide.isNear) plants(wide, if (isDry) TreeKinds.ofDryLand else TreeKinds.usual)
    else ArraySeq(PartModel(wide.place)(Model(Node("trees", parts = ArraySeq(MeshPart(mesh(wide.planting.trees, wide.planting.grown, wide.ground.heights, GroundPoint(middleX, middleZ)), material, limits = LodLimits(most = 2)))))))
  }

  /** Who stands at the border of the region has these trees before the eyes. */
  private def plants(wide: WideSquare, planted: TreeKinds): ArraySeq[PartThing] = {
    val (trees, standings) = (wide.planting.trees, new Standings)
    for (i <- FastRange(trees.size)) {
      val place = trees(i)
      val seed = LandParcels.hash(Math.floor(place.x * 8).toInt, Math.floor(place.z * 8).toInt)
      val kinds = wide.map.at(place.x, place.z) match {
        case LandUse.Town => planted.ofGardens
        case LandUse.Meadow => planted.ofCourts
        case _ => planted.ofParks
      }
      // those of a kind keep together, but not all
      val group = if (LandParcels.share(seed, 1) < 0.5) seed else LandParcels.hash(Math.floor(place.x / 40).toInt, Math.floor(place.z / 40).toInt)
      val tree = kinds((LandParcels.share(group, 2) * kinds.length).toInt)
      val source = tree.sources((LandParcels.share(seed, 3) * tree.shapes).toInt)
      standings.add(source, Placement.at(place.x, wide.ground.heights.height(place.x, place.z) - 0.1, place.z, yaw = LandParcels.share(seed, 4) * 2 * Math.PI, scale = 0.75 + 0.4 * LandParcels.share(seed, 5)))
    }
    standings.things
  }

  /** @param grown  times the size of a true crown
   * @param middle where the mesh has its zero */
  def mesh(trees: FlatBuffer[GroundPoint], grown: Double, ground: HeightMap, middle: GroundPoint)(using Arena): Mesh = {
    val sheet = new Sheet(middle.x, middle.z)
    val coarse = ArrayBuffer[(Int, Array[Int])]()
    for (number <- FastRange(trees.size)) {
      val tree = trees(number)
      val seed = LandParcels.hash(Math.floor(tree.x * 8).toInt, Math.floor(tree.z * 8).toInt)
      def share(number: Int): Double = LandParcels.share(seed, number)

      val radius = grown * (2.6 + 2.6 * share(1))
      val height = radius * (1.9 + 0.7 * share(2))
      val foot = ground.height(tree.x, tree.z) + 0.6
      val light = 0.75 + 0.55 * share(3)
      val yellow = 0.85 + 0.35 * share(4)
      val turn = share(5) * 2 * Math.PI

      def corner(across: Double, up: Double, angle: Double): Int = {
        val (x, z) = (Math.cos(angle) * across, Math.sin(angle) * across)
        // what is low in a crown is in its shade
        val shade = light * (0.45 + 0.55 * up)
        sheet.vertex(tree.x + x * radius, foot + up * height, tree.z + z * radius, Pga3dVector(x, 1.4 * (up - 0.35), z).normalizedByNorm, 0, 0, LinearColor(0.046 * shade * yellow, 0.074 * shade, 0.024 * shade))
      }

      val (bottom, top) = (corner(0.02, 0, turn), corner(0.02, 1, turn))
      val low = Array.tabulate(5)(i => corner(0.85 + 0.25 * share(10 + i), 0.36, turn + i * step))
      coarse += ((top, low))
      val high = Array.tabulate(5)(i => corner(0.62 + 0.25 * share(20 + i), 0.76, turn + (i + 0.5) * step))
      for (i <- 0 until 5) {
        val next = (i + 1) % 5
        sheet.triangle(bottom, low(i), low(next))
        sheet.triangle(low(i), high(i), low(next))
        sheet.triangle(low(next), high(i), high(next))
        sheet.triangle(high(i), top, high(next))
      }
    }
    val fine = sheet.triangles * 3
    for ((top, low) <- coarse; i <- 0 until 5) sheet.triangle(low(i), top, low((i + 1) % 5))
    val mesh = sheet.mesh("trees")
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, ArraySeq(MeshLod(0, fine, error = 0), MeshLod(fine, sheet.triangles * 3 - fine, error = 1.3 * grown)))
  }

  private val step = 2 * Math.PI / 5
}
