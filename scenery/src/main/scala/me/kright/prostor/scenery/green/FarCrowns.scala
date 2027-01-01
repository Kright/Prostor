package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.MathUtil.{interpolate, smoothStep}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.loading.{PartModel, PartThing}
import me.kright.prostor.model.*
import me.kright.prostor.region.site.{CellSite, Chance}
import me.kright.prostor.region.{GroundPoint, RegionCell, RegionHeights}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Trees of a cell from kilometres away: soft bodies, one for each group of them, in one mesh. */
object FarCrowns {
  private[green] inline val group = 25.0
  /** m² of crowns that a body stands for at least; a tree alone is no pixel there */
  private inline val least = 60.0

  def things(plan: RegionCell, isDry: Boolean): ArraySeq[PartThing] = {
    val side = Math.round(RegionCell.side / group).toInt
    val groups = Array.fill(side * side)(new CrownGroup)
    val trees = new TreePlanner(new CellSite(plan, step = 2), isDry, hasBushes = false).trees
    for (tree <- trees if !tree.tree.isBush)
      groups(Math.clamp(((tree.place.z - plan.square.north) / group).toLong, 0, side - 1) * side + Math.clamp(((tree.place.x - plan.square.west) / group).toLong, 0, side - 1)).add(tree)
    val bodies = groups.to(ArraySeq).filter(_.crowns > least)
    if (bodies.isEmpty) ArraySeq.empty else {
      val middle = GroundPoint(plan.square.middleX, plan.square.middleZ)
      ArraySeq(PartModel(Placement.at(middle.x, 0, middle.z))(mesh(bodies, middle, plan.heights)))
    }
  }

  private def mesh(bodies: ArraySeq[CrownGroup], middle: GroundPoint, heights: RegionHeights)(using Arena): Model = {
    val (places, normals, colors) = (ArrayBuffer.empty[Pga3dPoint], ArrayBuffer.empty[Pga3dVector], ArrayBuffer.empty[LinearColor])
    val (fine, coarse) = (ArrayBuffer.empty[Int], ArrayBuffer.empty[Int])
    for (body <- bodies) {
      val at = body.at
      val radius = Math.min(Math.sqrt(body.crowns / Math.PI) * 1.05, group * 0.72) * (1 + 0.3 * body.dense * (Chance.at(at, "wide") - 0.4))
      val height = body.height * (1 + 0.35 * body.dense * (Chance.at(at, "high") - 0.5))
      val ground = heights.land(at.x, at.z)
      val first = places.size
      places += Pga3dPoint(at.x - middle.x, ground + height, at.z - middle.z)
      normals += Pga3dVector(0, 1, 0)
      colors += body.color
      for (i <- 0 until sides) {
        val angle = 2 * Math.PI * (i + Chance.at(at, "turn")) / sides
        val (x, z) = (Math.sin(angle), Math.cos(angle))
        for ((far, y, up, shade) <- Array((0.78, 0.72, 0.8, 0.9), (1.0, 0.12, 0.1, 0.45))) {
          places += Pga3dPoint(at.x - middle.x + x * radius * far, ground + height * y, at.z - middle.z + z * radius * far)
          normals += Pga3dVector(x, up, z).normalizedByNorm
          colors += body.color * shade
        }
        val (upper, lower) = (first + 1 + 2 * i, first + 2 + 2 * i)
        val (nextUpper, nextLower) = (first + 1 + 2 * ((i + 1) % sides), first + 2 + 2 * ((i + 1) % sides))
        fine ++= Array(first, upper, nextUpper, upper, lower, nextLower, upper, nextLower, nextUpper)
        coarse ++= Array(first, lower, nextLower)
      }
    }
    var i = -1
    val whole = Mesh("crowns", FlatArray.from(places.to(ArraySeq)), (fine ++ coarse).toArray, normals = FlatArray.from(normals.to(ArraySeq))).colored { (_, _) =>
      i += 1
      colors(i)
    }
    // by hand: a simplifier takes whole bodies away, and a mesh that has versions keeps them
    val made = new Mesh(whole.name, whole.positions, whole.surface, whole.hasTangents, whole.colors, whole.indices, ArraySeq(MeshLod(0, fine.length, 0), MeshLod(fine.length, coarse.length, error = 2.5)))
    Model(Node("crowns", parts = ArraySeq(new MeshPart(made, Material("crowns", roughness = 0.95, specular = 0.2), limits = LodLimits(most = 1)))))
  }

  private inline val sides = 6
}


/** The trees of a square together. */
private final class CrownGroup {
  /** m² */
  var crowns = 0.0
  private var x, z, heights, red, green, blue = 0.0
  /** the one whose lot is the least */
  private var chosen: StandingTree | Null = null
  private var least = 1.0

  def add(tree: StandingTree): Unit = {
    val crown = Math.PI * tree.crownRadius * tree.crownRadius
    val color = tree.tree.kind.leafColor
    crowns += crown
    x += tree.place.x * crown
    z += tree.place.z * crown
    heights += tree.height * crown
    red += color.r * crown
    green += color.g * crown
    blue += color.b * crown
    val lot = Chance.at(tree.place, "of a group")
    if (lot < least) {
      least = lot
      chosen = tree
    }
  }

  /** 1 in a wood, where the trees fill their square: 0 for a few in a street */
  def dense: Double = smoothStep(0.25, 0.7, crowns / (FarCrowns.group * FarCrowns.group))

  /** The middle of a few. In a wood that would be the middle of the square, and all woods an orchard: there it is near one of the trees. */
  def at: GroundPoint = {
    val middle = GroundPoint(x / crowns, z / crowns)
    middle + (chosen.nn.place - middle) * (0.85 * dense)
  }

  def height: Double = heights / crowns

  /** a crown shades itself, so it is darker than its leaves */
  def color: LinearColor = {
    val own = chosen.nn.tree.kind.leafColor
    def mixed(sum: Double, ofOne: Double): Double = 0.75 * interpolate(sum / crowns, ofOne, 0.5 * dense)
    LinearColor(mixed(red, own.r), mixed(green, own.g), mixed(blue, own.b))
  }
}
