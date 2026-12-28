package me.kright.prostor.nature.road

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.nature.{RoadBridge, RoadOutline}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** What is seen of a bridge: its road, a box of concrete under it with a border on each side, rails, piers, and a plate of steel over the joint at each end. */
private[nature] final class BridgeModel(name: String, on: RoadBridge, materials: DeckMaterials)(using Arena) {
  import BridgeModel.*

  private val line = on.line
  private val origin = pointAt(0, 0)
  /** metres that the plate over a joint is thick: a road of earth has ruts there, between which the ground is drawn by its cells */
  private val plate = if (line.road.isPaved) 0.015 else 0.05
  /** metres from the beginning of the bridge to each row of what goes along it */
  private val rows: Array[Double] = {
    val steps = Math.ceil(on.length / 2 - 1e-6).toInt
    Array.tabulate(steps + 1)(i => on.length * i / steps)
  }

  def node: Node = {
    val placement = Placement.at(origin.x, origin.y, origin.z)
    val deck = sheets("road", on.halfWidth - border, rows = beforeRows ++ rows ++ afterRows, lowered = metres => if (metres < 0 || metres > on.length) underGround else 0)
      .map(MeshPart(_, materials.ofDeck(line.road), limits = versions))
    val plates = Seq(0.0 -> 1, on.length -> -1).flatMap { (end, inwards) =>
      val across = Array(-0.15, -0.13, 0.63, 0.65).map(metres => end + inwards * metres).sorted
      sheets("joint", on.halfWidth - border, across, lowered = metres => if (metres == across.head || metres == across.last) 0.02 else -plate).map(MeshPart(_, materials.worn))
    }
    val sides = Seq(-1, 1).flatMap(side => lofted("border", ArraySeq((side * on.halfWidth, -underTop - 0.05), (side * on.halfWidth, borderHeight), (side * (on.halfWidth - border), borderHeight), (side * (on.halfWidth - border), -underTop - 0.05))))
    val concrete = (lofted("box", box) ++ sides ++ piers).map(MeshPart(_, materials.concrete, limits = versions))
    Node(name, placement, ArraySeq.from(deck ++ plates ++ concrete ++ rails.map(MeshPart(_, materials.steel))), children = posts)
  }

  /** its underside is narrower */
  private def box: ArraySeq[(Double, Double)] = {
    val (half, deep) = (on.halfWidth, on.bridge.deck)
    val narrow = half - Math.min(1.5 * deep, 0.4 * half)
    ArraySeq((-half, -underTop), (-half, -Math.max(0.4 * deep, underTop + 0.02)), (-narrow, -deep), (narrow, -deep), (half, -Math.max(0.4 * deep, underTop + 0.02)), (half, -underTop))
  }

  private def rails: Seq[Mesh] = {
    val high = on.bridge.rail
    if (high == 0) Seq.empty else {
      // a beam for wheels, and one more for hands if there is room over it
      val top = RoadOutline.rail.map(_._2).max
      val lift = if (high < top + 0.15) high - top else 0
      val beam = RoadOutline.rail.map((aside, up) => (aside, Math.max(up + lift, borderHeight)))
      val bar = ArraySeq((-0.035, high - 0.07), (0.035, high - 0.07), (0.035, high), (-0.035, high))
      for (side <- Seq(-1, 1); outline <- if (high < top + 0.15) Seq(beam) else Seq(beam, bar); mesh <- lofted("rail", outline.map((aside, up) => (side * on.railAt + aside, up)), isSharp = outline eq bar)) yield mesh
    }
  }

  private def posts: ArraySeq[Node] = {
    val high = on.bridge.rail
    if (high == 0) ArraySeq.empty else {
      val count = Math.ceil(on.length / postsApart).toInt
      val places = for (i <- 0 to count; side <- Seq(-1, 1)) yield {
        val metres = 0.1 + (on.length - 0.2) * i / count
        val at = pointAt(metres, side * on.railAt)
        Placement.at(at.x - origin.x, at.y - origin.y, at.z - origin.z, yaw = Placement.anglesOf(place(metres, 0).pose.axisZ).yaw)
      }
      val post = SolidMesh.box("post", -0.03, 0, -0.05, 0.03, high - 0.02, 0.05)
      ArraySeq(Node("posts", parts = ArraySeq(MeshPart(post, materials.steel)), copies = FlatArray.from(ArraySeq.from(places))))
    }
  }

  private def piers: Seq[Mesh] = on.piers.map { pier =>
    val (x, y, z) = (pier.foot.x - origin.x, pier.foot.y - origin.y, pier.foot.z - origin.z)

    def ring(up: Double, radius: Double): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(24)(i => Pga3dPoint(x + radius * Math.cos(i * Math.PI / 12), y + up, z - radius * Math.sin(i * Math.PI / 12)))

    // into the ground, which is coarse far off, and into the box, which leans
    SolidMesh.loft("pier", ArraySeq(ring(-3, pier.radius), ring(pier.height + 0.3 * on.bridge.deck, pier.radius)))
  }

  /** an outline along the bridge, in pieces */
  private def lofted(of: String, outline: ArraySeq[(Double, Double)], isSharp: Boolean = true): Seq[Mesh] = {
    val corners = if (isSharp) RoadOutline.sharp(outline*) else outline
    for (part <- pieces(rows)) yield SolidMesh.loft(of, ArraySeq.from(part).map { metres =>
      // between the two edges, for the camber is no part of it
      val (right, left) = (pointAt(metres, -on.halfWidth), pointAt(metres, on.halfWidth))
      corners.map { (aside, up) =>
        val share = (aside / on.halfWidth + 1) / 2
        Pga3dPoint(right.x + (left.x - right.x) * share - origin.x, right.y + (left.y - right.y) * share + up - origin.y, right.z + (left.z - right.z) * share - origin.z)
      }
    })
  }

  /** The surface of the road, in pieces: uv are metres to the left of the middle and along. */
  private def sheets(of: String, half: Double, rows: Array[Double], lowered: Double => Double): Seq[Mesh] = {
    def at(metres: Double, column: Int): Pga3dPoint = {
      val point = pointAt(metres, half * (2.0 * column / columns - 1))
      Pga3dPoint(point.x - origin.x, point.y - origin.y - lowered(metres), point.z - origin.z)
    }

    val grid = rows.map(metres => Array.tabulate(columns + 1)(at(metres, _)))

    def normal(row: Int, column: Int): Pga3dVector = {
      val ahead = grid(Math.min(row + 1, rows.length - 1))(column) - grid(Math.max(row - 1, 0))(column)
      val left = grid(row)(Math.min(column + 1, columns)) - grid(row)(Math.max(column - 1, 0))
      Pga3dVector.crossRightHanded(ahead, left).normalizedByNorm
    }

    var first = 0
    for (part <- pieces(rows)) yield {
      val from = first
      first += part.length - 1
      val vertices = for (row <- part.indices; column <- 0 to columns) yield (from + row, column)
      val triangles = for (row <- 0 until part.length - 1; column <- 0 until columns; here = row * (columns + 1) + column; next = here + columns + 1; corner <- Seq(here, next, next + 1, here, next + 1, here + 1)) yield corner
      Mesh(of, FlatArray.from(ArraySeq.from(vertices.map((row, column) => grid(row)(column)))), triangles.toArray,
        FlatArray.from(ArraySeq.from(vertices.map((row, column) => Uv(half * (2.0 * column / columns - 1), rows(row))))),
        FlatArray.from(ArraySeq.from(vertices.map((row, column) => normal(row, column)))))
    }
  }

  /** some 100 m each: the end of one row is the beginning of the next */
  private def pieces(rows: Array[Double]): Seq[Array[Double]] = {
    val count = Math.max(Math.round((rows.last - rows.head) / ofPiece).toInt, 1)
    val cuts = (0 to count).map(i => i * (rows.length - 1) / count)
    cuts.indices.tail.map(i => rows.slice(cuts(i - 1), cuts(i) + 1))
  }

  /** The road goes on for some metres under the ground: far off its cells come down to the bank before the bridge begins. */
  private def beforeRows: Array[Double] = if (hasRoad(-1)) Array(-4.0, -2.0, -0.05).filter(hasRoad) else Array.empty

  private def afterRows: Array[Double] = if (hasRoad(on.length + 1)) Array(0.05, 2.0, 4.0).map(on.length + _).filter(hasRoad) else Array.empty

  private def hasRoad(metres: Double): Boolean = line.road.isClosed || on.from + metres >= 0 && on.from + metres <= line.length

  private def pointAt(metres: Double, aside: Double): Pga3dPoint = place(metres, aside).pose.origin

  private def place(metres: Double, aside: Double): Placement = {
    val along = on.from + metres
    line.place(if (line.road.isClosed) ((along % line.length) + line.length) % line.length else Math.clamp(along, 0.0, line.length), aside)
  }
}


private[nature] object BridgeModel {
  /** the road and the box are drawn by versions of their own: coarser ones than this would come through each other */
  private val versions = LodLimits(error = 0.1)
  /** metres of the raised border on which the rails stand, its height over the road, and how deep the box lies under the road */
  private inline val border = 0.25
  private inline val borderHeight = 0.15
  private inline val underTop = 0.25
  /** metres that the road lies under the ground before and after the bridge */
  private inline val underGround = 0.03
  private inline val postsApart = 2.0
  private inline val ofPiece = 100.0
  private inline val columns = 12
}
