package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Pad}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Parameters of the material of a [[Yard]]. The `u` of its mesh: metres from the border inwards, 0 for what looks as the land. */
final case class YardOwn(ground: GpuAddress[GroundPaint], pad: Pad[8] = Pad()) derives GpuStruct


/** A ground that a program draws by itself in a [[Plot]]: streets with blocks between them that stand a kerb higher, going over into the land at its border.
 *
 * @param cells along each side
 * @param at     x and z of a corner of a cell, by shares of 0 to 1 of the way across
 * @param whole  what it is a part of */
final class Yard(land: Land, cells: Int, at: (Double, Double) => (Double, Double), whole: Plot | Null = null) {
  private val block = 12
  private val kerb = 0.12

  val plot: Plot = if (whole != null) whole else new Plot((0 until 4 * cells).map { i =>
    val along = (i % cells).toDouble / cells
    val (x, z) = i / cells match {
      case 0 => at(along, 0)
      case 1 => at(1, along)
      case 2 => at(1 - along, 1)
      case _ => at(0, 1 - along)
    }
    Pga3dPoint(x, 0, z)
  }.toArray, step = 100)

  private def isBlock(column: Int, row: Int): Boolean =
    column >= 0 && row >= 0 && column < cells && row < cells && column % block > 1 && row % block > 1

  private def isLawn(column: Int, row: Int): Boolean = isBlock(column, row) && (column / block + row / block) % 3 == 0

  private def corner(column: Int, row: Int, over: Double): Pga3dPoint = {
    val (x, z) = at(column.toDouble / cells, row.toDouble / cells)
    Pga3dPoint(x, land.heightAround(x, z) + over, z)
  }

  def model(material: Material)(using Arena): Model = {
    val origin = corner(cells / 2, cells / 2, 0)
    val places = ArrayBuffer.empty[Pga3dPoint]
    val colors = ArrayBuffer.empty[LinearColor]
    val uvs = ArrayBuffer.empty[Uv]
    val triangles = ArrayBuffer.empty[Int]

    def quad(corners: Seq[Pga3dPoint], color: LinearColor, isLand: Boolean): Unit = {
      val first = places.length
      for (place <- corners) {
        places += Pga3dPoint(0, 0, 0) + (place - origin)
        colors += color
        uvs += Uv(if (isLand) 0 else -plot.fromBorder(place.x, place.z), 0)
      }
      val up = Pga3dVector.crossRightHanded(corners(1) - corners(0), corners(2) - corners(0)).y
      triangles ++= (if (up >= 0) Seq(0, 1, 2, 0, 2, 3) else Seq(0, 2, 1, 0, 3, 2)).map(first + _)
    }

    val street = LinearColor(0.07, 0.07, 0.07)
    val paving = LinearColor(0.22, 0.20, 0.17)
    for (row <- 0 until cells; column <- 0 until cells) {
      val over = if (isBlock(column, row)) kerb else 0
      quad(Seq((column, row), (column, row + 1), (column + 1, row + 1), (column + 1, row)).map(corner(_, _, over)), if (over > 0) paving else street, isLawn(column, row))
    }
    // kerbs and the side of the whole, seen from both sides
    val granite = LinearColor(0.35, 0.34, 0.32)
    for (row <- 0 until cells; column <- 0 until cells) {
      for ((dx, dz) <- Seq((1, 0), (-1, 0), (0, 1), (0, -1))) {
        val isEdge = column + dx < 0 || column + dx == cells || row + dz < 0 || row + dz == cells
        if (isEdge || (isBlock(column, row) && !isBlock(column + dx, row + dz))) {
          val (c, r) = (column + (if (dx > 0) 1 else 0), row + (if (dz > 0) 1 else 0))
          val (toC, toR) = if (dx != 0) (c, r + 1) else (c + 1, r)
          val top = if (isBlock(column, row)) kerb else 0
          val foot = if (isEdge) -0.5 else 0.0
          val wall = Seq(corner(c, r, foot), corner(toC, toR, foot), corner(toC, toR, top), corner(c, r, top))
          for (corners <- Seq(wall, wall.reverse)) {
            val first = places.length
            for (place <- corners) {
              places += Pga3dPoint(0, 0, 0) + (place - origin)
              colors += granite
              uvs += Uv(-plot.fromBorder(place.x, place.z), 0)
            }
            triangles ++= Seq(0, 1, 2, 0, 2, 3).map(first + _)
          }
        }
      }
    }
    val mesh = Mesh("yard", FlatArray.from(places), triangles.toArray, FlatArray.from(uvs))
    var vertex = -1
    val colored = mesh.colored { (_, _) =>
      vertex += 1
      colors(vertex)
    }
    Model(Node("yard", Placement.at(origin.x, origin.y, origin.z),
      ArraySeq(MeshPart(colored, material, limits = LodLimits(most = 1)))))
  }

  /** on every third block */
  def houses: FlatArray[Placement] = FlatArray.from(for {
    row <- ArraySeq.from(0 until cells / block); column <- ArraySeq.from(0 until cells / block); if (row + column) % 3 == 1
  } yield {
    val place = corner(column * block + 7, row * block + 7, 0)
    Placement.at(place.x, place.y, place.z, yaw = 0.0)
  })
}


object Yard {
  val yard: MaterialType[YardOwn] = MaterialType("yard", """
    Surface surface(SurfacePoint at, MaterialRow row, YardOwn own) {
      Surface land = groundSurface(at, row, own.ground.at[0]);
      return groundMixed(land, standardSurface(at, row), smoothstep(0.0, 6.0, at.uv.x));
    }""", surfaceUses = ArraySeq(NatureGlsl.paint))((_, _) => YardOwn(GpuAddress(0)))

  val material: Material = Material("yard", roughness = 0.9, slot = MaterialSlot("yard", Map.empty, Map.empty))

  def show(app: ProstorApp, yard: Yard): LoadedModel = {
    app.build("house", yard.houses)(Model(SolidMesh.box("house", -9, -3, -6, 9, 9, 6), Material("plaster", baseColor = LinearColor(0.5, 0.42, 0.3), roughness = 0.9)))
    app.build("yard")(yard.model(material))
  }

  def paint(app: ProstorApp, ground: Ground, loaded: LoadedModel): Unit = {
    val model = loaded.model
    if (model != null) {
      app.scene.change(model.parameters("yard", yard), YardOwn(ground.paint))
    }
  }
}
