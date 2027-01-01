package me.kright.prostor.region

import me.kright.gametools.mathutil.FastRange
import org.locationtech.jts.geom.Envelope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Puts pieces of decks together to whole bridges, and tells where their piers stand: where the outline of the bridge is wider, if it is told, else at like distances, but not on a street. */
private final class SpanPlanner(edges: Iterable[DeckEdge], atNode: mutable.LongMap[mutable.ArrayBuffer[DeckEdge]], cells: ArraySeq[RegionCell], isOnGround: Long => Boolean) {
  private val outlines = new PlaceIndex(cells.flatMap(_.areas).filter(GroundPlan.isBridge))(area => Jts.box(area.shape.outline))
  private val roads = new PlaceIndex(cells.flatMap(_.streets).filter(street => GroundPlan.isOnGround(street) && street.kind.isForCars))(street => {
    val box = Jts.box(street.line.points)
    box.expandBy(street.width)
    box
  })

  /** metres from the beginning of the span to the ends of an edge */
  val begins, ends = mutable.HashMap.empty[DeckEdge, Double]
  private val found = ArraySeq.newBuilder[BridgeSpan]
  private var count = 0

  for (edge <- edges.toVector.sortBy(edge => (edge.isRail, !edge.isForCars, -edge.width, edge.from, edge.to)) if edge.span < 0) {
    edge.span = count
    val chain = mutable.ArrayDeque((edge = edge, isForward = true))
    var next = after(edge, edge.to, edge.b - edge.a)
    while (next != null) {
      chain.append(next)
      next = after(next.edge, if (next.isForward) next.edge.to else next.edge.from, if (next.isForward) next.edge.b - next.edge.a else next.edge.a - next.edge.b)
    }
    next = after(edge, edge.from, edge.a - edge.b)
    while (next != null) {
      // found backwards
      chain.prepend((next.edge, !next.isForward))
      next = after(next.edge, if (next.isForward) next.edge.to else next.edge.from, if (next.isForward) next.edge.b - next.edge.a else next.edge.a - next.edge.b)
    }
    var along = 0.0
    for (one <- chain) {
      begins(one.edge) = if (one.isForward) along else along + one.edge.length
      ends(one.edge) = if (one.isForward) along + one.edge.length else along
      along += one.edge.length
    }
    found += span(ArraySeq.from(chain), along)
    count += 1
  }

  val all: ArraySeq[BridgeSpan] = found.result()

  private def after(edge: DeckEdge, node: Long, way: GroundPoint): (edge: DeckEdge, isForward: Boolean) | Null = {
    if (isOnGround(node)) return null
    var best: (edge: DeckEdge, isForward: Boolean) | Null = null
    var straightest = 0.75
    for (other <- atNode(node) if other.span < 0 && other.isRail == edge.isRail && other.isForCars == edge.isForCars && other.isSteps == edge.isSteps) {
      val isForward = other.from == node
      val there = if (isForward) other.b - other.a else other.a - other.b
      val turn = (way.x * there.x + way.z * there.z) / (way.length * there.length + 1e-9)
      if (turn > straightest) {
        straightest = turn
        best = (other, isForward)
      }
    }
    if (best != null) best.nn.edge.span = edge.span
    best
  }

  private def span(chain: ArraySeq[(edge: DeckEdge, isForward: Boolean)], length: Double): BridgeSpan = {
    val starts = chain.scanLeft(0.0)((sum, one) => sum + one.edge.length)
    def placeAt(along: Double): (at: GroundPoint, way: GroundPoint) = {
      var i = 0
      while (i < chain.length - 1 && starts(i + 1) < along) i += 1
      val (edge, isForward) = chain(i)
      val share = Math.clamp((along - starts(i)) / edge.length, 0.0, 1.0)
      val (from, to) = if (isForward) (edge.a, edge.b) else (edge.b, edge.a)
      (from + (to - from) * share, (to - from) * (1 / edge.length))
    }
    val middle = placeAt(length / 2)
    val around = areasAt(middle.at)
    val structure = (chain(0).edge.bridge +: around.map(_.bridge)).find(_ != null).orNull
    val isStone = structure == BridgeStructure.StoneArches
    val isArched = isStone || structure == BridgeStructure.Arches
    val ofOutline = if (around.isEmpty || length < 24) ArraySeq.empty[(at: Double, width: Double)] else bulges(length, along => placeAt(along))
    if (ofOutline.nonEmpty) return BridgeSpan(length, ofOutline.map(_.at).toArray, ofOutline.map(_.width).sum / ofOutline.length, isArched, isStone)
    val usual = if (isArched) 26.0 else 30.0
    val between = Math.rint(length / usual).toInt
    val piers = for (i <- 1 until Math.max(1, between); at <- free(length * i / between, along => placeAt(along), isArched)) yield at
    BridgeSpan(length, piers.toArray, if (isArched) 3.4 else 1.3, isArched, isStone)
  }

  private def areasAt(at: GroundPoint): ArraySeq[RegionArea] =
    ArraySeq.from(outlines.near(at)).filter(_.shape.contains(at.x, at.z))

  /** a place near for a pier that stands in no carriageway */
  private def free(along: Double, placeAt: Double => (at: GroundPoint, way: GroundPoint), isArched: Boolean): Option[Double] =
    if (isArched) Some(along) else Iterator(0, 3, -3, 6, -6, 9, -9).map(along + _).find { there =>
      val at = placeAt(there).at
      val point = Jts.factory.createPoint(Jts.coordinate(at)).nn
      !roads.near(at).exists(street => street.line.toJts.distance(point) < street.width / 2 + 1)
    }

  /** where the outline of the bridge stands out: there are its piers */
  private def bulges(length: Double, placeAt: Double => (at: GroundPoint, way: GroundPoint)): ArraySeq[(at: Double, width: Double)] = {
    val step = 0.5
    val count = (length / step).toInt
    def reach(at: GroundPoint, aside: GroundPoint): Double = {
      val areas = outlines.near(new Envelope(at.x - 16, at.x + 16, at.z - 16, at.z + 16))
      var out = 0.0
      while (out < 15 && areas.exists(_.shape.contains(at.x + aside.x * (out + 0.4), at.z + aside.z * (out + 0.4)))) out += 0.4
      out
    }
    val widths = Array.tabulate(count) { i =>
      val (at, way) = placeAt((i + 0.5) * step)
      (reach(at, way.right), reach(at, way.right * -1))
    }
    val (right, left) = (widths.map(_(0)).sorted.apply(count / 2), widths.map(_(1)).sorted.apply(count / 2))
    val isWide = widths.map(width => width(0) > right + 1 || width(1) > left + 1)
    val found = ArraySeq.newBuilder[(at: Double, width: Double)]
    var from = -1
    for (i <- 0 to count) {
      val wide = i < count && isWide(i)
      if (wide && from < 0) from = i
      else if (!wide && from >= 0) {
        val width = (i - from) * step
        if (width > 1.2 && width < 16 && from > 4 && i < count - 4) found += (((from + i) / 2.0 * step, width))
        from = -1
      }
    }
    found.result()
  }
}
