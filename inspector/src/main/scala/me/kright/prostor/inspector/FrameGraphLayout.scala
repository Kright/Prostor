package me.kright.prostor.inspector

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Where the cards of a graph lie. A column is a pass, in the order of the frame, with what it has written under it; the first one is what was
 * there before. So the layout is the same while the passes are, nothing is to be untangled, and a wire has its way: between the columns and in lanes
 * above them, never over a card.
 *
 * @param isFolded whether the passes of a scope, so many of them, are one column */
private[inspector] final class FrameGraphLayout(graph: FrameGraph, isFolded: (FrameGraphScope, Int) => Boolean) {
  import FrameGraphLayout.*
  import FrameRowPaths.firstOf

  val cards = ArrayBuffer[FrameGraphCard]()
  val bands = ArrayBuffer[FrameGraphBand]()
  val wires = ArrayBuffer[FrameGraphWire]()
  /** in heights of a letter */
  var width, height = 0f

  private val passes = graph.passes
  /** the pass or the group of each column; the first is without */
  private val heads = ArrayBuffer[FrameGraphCard | Null](null)
  private val columnOfPass = new Array[Int](passes.length)
  private val cardOf = mutable.HashMap[FrameGraphState, FrameGraphCard]()

  addColumns(0, passes.length, around = null)
  addStates()
  connect()
  place()

  def cardNamed(name: String): FrameGraphCard | Null = cards.find(_.name == name).orNull

  /** @param around the group all of them are in */
  private def addColumns(from: Int, until: Int, around: FrameGraphScope | Null): Unit = {
    val depth = if (around == null) 0 else around.depth + 1
    var first = from
    while (first < until) {
      val scope = scopeAt(passes(first), depth)
      var next = first + 1
      if (scope != null) {
        while (next < until && (scopeAt(passes(next), depth) eq scope)) next += 1
        addGroup(first, next, scope)
      } else {
        val prefix = firstOf(passes(first).label)
        while (next < until && scopeAt(passes(next), depth) == null && firstOf(passes(next).label) == prefix) next += 1
        // the name of the whole group already says it
        if (around != null && (around.label == prefix || (first == from && next == until))) addSingles(first, next)
        else addGroup(first, next, alike(around, prefix, passes(first)))
      }
      first = next
    }
  }

  private def addGroup(from: Int, until: Int, scope: FrameGraphScope): Unit = {
    if (until - from == 1) addColumn(from, until, scope)
    else if (isFolded(scope, until - from)) addColumn(from, until, scope)
    else {
      val band = new FrameGraphBand(scope, firstColumn = heads.length)
      // before those inside
      bands += band
      if (scope.isAlike) addSingles(from, until) else addColumns(from, until, scope)
      band.lastColumn = heads.length - 1
    }
  }

  private def addSingles(from: Int, until: Int): Unit = for (i <- from until until) addColumn(i, i + 1, passes(i).scope)

  private def addColumn(from: Int, until: Int, scope: FrameGraphScope | Null): Unit = {
    val inside = passes.slice(from, until).to(ArraySeq)
    val column = heads.length
    for (i <- from until until) columnOfPass(i) = column
    val one = inside(0)
    val card =
      if (inside.length == 1) new FrameGraphCard(one.path, one.name, column, group = "", inside, ArraySeq.empty)
      else new FrameGraphCard(s"${scope.nn.path} folded", scope.nn.label, column, scope.nn.group, inside, ArraySeq.empty)
    heads += card
    cards += card
  }

  private def addStates(): Unit = {
    val found = ArrayBuffer[FrameGraphState]()
    for (pass <- passes; use <- pass.reads if use.state.writer == null && !found.contains(use.state)) found += use.state
    addCards(column = 0, found.sortBy(-_.resource.bytes), mostPictures = 0, mostOthers = 0)

    val readOutside = mutable.HashSet[FrameGraphState]()
    for (pass <- passes; use <- pass.reads) {
      val writer = use.state.writer
      if (writer != null && columnOfPass(writer.index) != columnOfPass(pass.index)) readOutside += use.state
    }
    for (column <- 1 until heads.length) {
      val written = heads(column).nn.passes.iterator.flatMap(_.writes).map(_.state).distinct.toArray
      val isLast = written.reverseIterator.distinctBy(_.resource).toSet
      // what a group works for is seen, and what it needs on the way is gathered
      val (shown, inner) = written.filter(state => isLast(state) || readOutside(state)).partition(state => !heads(column).nn.isGroup || readOutside(state))
      addCards(column, shown, mostPictures = 8, mostOthers = 3)
      addCards(column, inner, mostPictures = 0, mostOthers = 0)
    }
  }

  /** More than so many are gathered by the beginnings of their labels.
   *
   * @param mostOthers buffers and images that are only filled */
  private def addCards(column: Int, states: collection.Seq[FrameGraphState], mostPictures: Int, mostOthers: Int): Unit = {
    val (drawn, others) = states.partition(_.resource.isDrawn)
    val mayGather = drawn.length > mostPictures
    val single = if (mayGather) ArrayBuffer.empty else drawn
    val rest = if (mayGather) states else others
    for (state <- single) addCard(column, ArraySeq(state), state.name, state.resource.label)
    if (rest.length <= mostOthers) for (state <- rest) addCard(column, ArraySeq(state), state.name, state.resource.label)
    else for (prefix <- rest.iterator.map(state => firstOf(state.resource.label)).distinct.toArray) {
      val alike = rest.iterator.filter(state => firstOf(state.resource.label) == prefix).to(ArraySeq)
      if (alike.length == 1) addCard(column, alike, alike(0).name, alike(0).resource.label)
      else addCard(column, alike, s"$prefix with ${alike(0).name}", s"$prefix/…")
    }
  }

  private def addCard(column: Int, states: ArraySeq[FrameGraphState], name: String, title: String): Unit = {
    val card = new FrameGraphCard(name, title, column, group = "", ArraySeq.empty, states)
    cards += card
    for (state <- states) cardOf(state) = card
  }

  private def connect(): Unit = {
    val wireOf = mutable.HashMap[FrameGraphCard, FrameGraphWire]()
    for (column <- 1 until heads.length) {
      val head = heads(column).nn
      val uses = head.passes.iterator.flatMap(_.reads).filter(use => writerColumn(use.state) != column && cardOf.contains(use.state)).toArray
      for (from <- uses.iterator.map(use => cardOf(use.state)).distinct) {
        val ofCard = uses.filter(use => cardOf(use.state) eq from)
        val port = new FrameGraphPort(from, isContinued = ofCard.exists(use => use.use.reads && use.use.writes), isMaybe = ofCard.forall(!_.use.reads))
        head.ports += port
        val wire = wireOf.getOrElseUpdate(from, new FrameGraphWire(from))
        wire.ends += ((head, port))
      }
    }
    for (card <- cards; wire <- wireOf.get(card)) wires += wire
    chooseLanes()
  }

  private def writerColumn(state: FrameGraphState): Int = {
    val writer = state.writer
    if (writer == null) 0 else columnOfPass(writer.index)
  }

  /** the short ones low, so few cross */
  private def chooseLanes(): Unit = {
    val lanes = ArrayBuffer[ArrayBuffer[FrameGraphWire]]()
    for (wire <- wires.filter(wire => wire.isFar(wire.ends.last.card)).sortBy(wire => (wire.last - wire.from.column, wire.from.column))) {
      val free = lanes.indexWhere(_.forall(other => other.last < wire.from.column || wire.last < other.from.column))
      if (free < 0) lanes += ArrayBuffer(wire) else lanes(free) += wire
      wire.lane = if (free < 0) lanes.length - 1 else free
    }
  }

  private def place(): Unit = {
    val laneCount = if (wires.isEmpty) 0 else wires.iterator.map(_.lane).max + 1
    val bandCount = if (bands.isEmpty) 0 else bands.iterator.map(_.scope.depth).max + 1
    val bandsTop = (laneCount + 1) * laneStep
    val cardsTop = bandsTop + bandCount * bandHeight + 0.4f

    val columnX = new Array[Float](heads.length + 1)
    var x = 0.5f
    for (column <- heads.indices) {
      // the wires that come down to this column, then the column, then those that leave it
      val arriving = if (heads(column) == null) ArrayBuffer.empty else heads(column).nn.ports.filter(_.from.column < column - 1)
      x += gap
      for (port <- arriving) {
        port.wireX = x
        x += wireStep
      }
      x += gap
      columnX(column) = x
      if (column > 0 || cards.exists(_.column == 0)) x += FrameGraphCard.width
      for (wire <- wires if wire.from.column == column) {
        x += wireStep
        wire.x = x
        wire.laneY = (laneCount - wire.lane) * laneStep
      }
    }
    width = x + 1f

    val columnY = Array.fill(heads.length)(cardsTop)
    // the head of a column first
    for (card <- cards) {
      val y = columnY(card.column)
      card.x = columnX(card.column)
      card.y = y
      var bottom = y + FrameGraphCard.titleHeight + card.lines.length * FrameGraphCard.lineHeight
      for (port <- card.ports) {
        port.y = bottom + FrameGraphCard.lineHeight / 2
        bottom += FrameGraphCard.lineHeight
      }
      if (card.picture != null) bottom += card.pictureHeight + FrameGraphCard.margin
      card.height = bottom + 0.3f - y
      columnY(card.column) = bottom + cardGap
    }
    height = columnY.max + 0.5f

    for (band <- bands) {
      band.x = columnX(band.firstColumn) - 0.2f
      band.width = columnX(band.lastColumn) + FrameGraphCard.width + 0.2f - band.x
      band.y = bandsTop + band.scope.depth * bandHeight
    }
  }
}


private[inspector] object FrameGraphLayout {
  inline val laneStep = 0.55f
  inline val bandHeight = 1.45f
  private inline val cardGap = 0.9f
  private inline val gap = 0.7f
  private inline val wireStep = 0.4f

  private def scopeAt(pass: FrameGraphPass, depth: Int): FrameGraphScope | Null = {
    val scope = pass.scope
    if (scope == null || scope.depth < depth) null else scope.at(depth)
  }

  /** the group of passes in a row whose labels begin alike */
  private def alike(around: FrameGraphScope | Null, prefix: String, first: FrameGraphPass): FrameGraphScope = {
    val before = if (around == null) "" else s"${around.group}/"
    new FrameGraphScope(around, prefix, path = s"${first.path} and so on", group = s"$before$prefix/", isAlike = true)
  }
}
