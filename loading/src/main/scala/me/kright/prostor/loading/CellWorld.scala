package me.kright.prostor.loading

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{CellRange, ModelException, Placement, WorldCell}
import me.kright.prostor.view.Viewpoint

import java.util.concurrent.ConcurrentLinkedQueue
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** A world made by a function, square by square, in the form that the distance asks for: coarse and wide squares far away, small ones around the eye. Only squares that are wanted are made and held, however large the
 * world is. Each place is covered by one square, never by none and never by two, from when the first that covers it is there: a square gives way when all the finer ones in it are there, and comes back before they go.
 *
 * It stands in a [[WorldStreamer]], as `app.world`, beside the parts of the program: one `follow` a frame, of either, is for both. All but the three functions is for the thread of the loop.
 *
 * @param key       begins the names of what the cache keeps: another one for all that `things` makes otherwise
 * @param cells     the squares of the finest form that there are; wider squares at their border reach over it
 * @param finest    the forms, the finest first: sides each a multiple of the one before, or equal, and each wanted farther than the one before
 * @param isDivided whether finer forms of a square have more to show than it does: false for open sea. Asked once for a square, of any side
 * @param box       around all that stands in a square, in the world
 * @param things    what stands in a square in one of the forms, nothing if there is nothing. It has to be the same each time. As the two others it is called by many threads at once and may take long */
final class CellWorld(val streamer: WorldStreamer, key: String, val cells: CellRange, finest: ArraySeq[CellForm], isDivided: WorldCell => Boolean = _ => true, box: WorldCell => Pga3dAABB = CellWorld.flat)
                     (things: (WorldCell, CellForm) => ArraySeq[PartThing]) extends AutoCloseable {
  CellWorld.requireInOrder(cells, finest)
  private var asked = finest
  private val levels = finest.length
  private val tree = new CellTree(this, finest.reverse.map(form => new CellGrid(cells, form.side, form.together)))
  private val memory = new CellMemory(levels, streamer.limits)
  private val groups = ArraySeq.fill(levels)(mutable.LongMap[CellGroup]())
  private val there = new Array[Int](levels)
  private var rootsOver = 0

  /** being told, in the order they were begun, those too that nobody needs any more */
  private val telling = ArrayBuffer[CellGroup]()
  /** told, and made by the streamer now */
  private val coming = ArrayBuffer[CellGroup]()
  /** came in this frame: the scene draws all of them */
  private val fresh = ArrayBuffer[CellGroup]()
  private var nextRoot, nextWaiting = 0

  // for these the distances were reckoned
  private var from, to = Pga3dPoint(0, Double.PositiveInfinity, 0)
  private var isPlanOld = true
  private var isShowOld, isLeaveOld = false
  private val share = new LoopShare(streamer.isAtOnce)

  private val cameNow, wentNow = ArrayBuffer[CellSquare]()
  private var cameList, wentList: ArraySeq[CellSquare] = ArraySeq.empty
  private val failures = new ConcurrentLinkedQueue[(cell: WorldCell, form: CellForm, why: Exception)]()
  private var onFailed: ((WorldCell, CellForm, Exception) => Unit) | Null = null
  private var isStart = true
  private var wholeNs = 0L
  private var isClosed = false

  streamer.join(this)

  /** Once a frame, before it is drawn: `streamer.follow`, which brings all else that is in it too. */
  def follow(viewpoint: Viewpoint): Unit = streamer.follow(viewpoint)

  /** Of the loop, in each frame: for all that is in the streamer, if its own `mostSeconds` are less. */
  var mostSeconds = 0.0005

  /** the finest first */
  def forms: ArraySeq[CellForm] = asked

  /** Others in nothing but in how far they are wanted. */
  def forms_=(forms: ArraySeq[CellForm]): Unit = {
    CellWorld.requireInOrder(cells, forms)
    require(forms.map(_.copy(until = 1)) == asked.map(_.copy(until = 1)), s"forms of a world change their `until` alone: ${asked.mkString(", ")} are to be ${forms.mkString(", ")}")
    asked = forms
    isPlanOld = true
  }

  /** So many times nearer than asked all forms but the coarsest end, for all that is wanted has no room in the limits of the scene; 1 when all is well. */
  def coarser: Double = memory.coarser

  /** Whose nodes are new in the scene since the last [[follow]], seen or not: the time to hang lamps on them. */
  def arrived: ArraySeq[CellSquare] = cameList

  /** whose nodes went out of it in the last [[follow]] */
  def left: ArraySeq[CellSquare] = wentList

  /** all that are there or on their way, the coarser before the finer ones */
  def squares: ArraySeq[CellSquare] = tree.squares

  /** that are there, seen or not */
  def count(form: CellForm): Int = there(levels - 1 - asked.indexOf(form))

  /** how much of the world is there in some form, 0 to 1 */
  def shareOfAll: Double = if (tree.wanted(0) == 0) 0 else rootsOver.toDouble / tree.wanted(0)

  /** how many of the finer squares that are wanted are there, 0 to 1 */
  def shareOfFiner: Double = if (tree.wantedFiner == 0) 1 else tree.thereFiner.toDouble / tree.wantedFiner

  /** nothing more is to come, here or in the streamer */
  def isSettled: Boolean = streamer.isSettled

  /** Tasks at once, as things are: many until all of the world was there once, and then so few that no thread of the loop or of the driver waits for a core. */
  def mostTasks: Int = if (isStart) CellWorld.tasksOfStart else CellWorld.tasksOfFlight

  /** `take` gets what could not be made, in place of who calls [[follow]]. The coarser square stays where that is all of a square, else the rest of it stands. It is tried again when it is wanted anew. */
  def onFailure(take: (WorldCell, CellForm, Exception) => Unit): this.type = {
    onFailed = take
    this
  }

  /** Waits for what is being told; all squares leave the scene. */
  override def close(): Unit = if (!isClosed) {
    isClosed = true
    for (group <- telling) {
      group.isDropped = true
      group.telling.nn.awaitEnd()
    }
    for (ofLevel <- groups; group <- ofLevel.valuesIterator) {
      val part = group.part
      if (part != null) part.close()
    }
    groups.foreach(_.clear())
    streamer.leave(this)
  }

  // for the streamer, in the order of a frame

  private[loading] def begin(viewpoint: Viewpoint): Unit = {
    val hasMoved = isAway(viewpoint)
    if (hasMoved) {
      from = viewpoint.position
      to = viewpoint.position + viewpoint.forecast * streamer.secondsAhead
    }
    if (coming.nonEmpty && streamer.arePartsSettled && memory.canGrow) makeRoom()
    if (hasMoved || isPlanOld) plan(hasMoved)
    show()
    takeTold()
    beginNext()
    // a run that waits has all of the coarsest told before one is made: they come by their distance, among all else that the streamer has
    while (streamer.isAtOnce && telling.exists(_.level == 0)) {
      takeTold()
      beginNext()
    }
    leave()
  }

  /** what came into the scene and what failed stands in no picture yet */
  private[loading] def end(): Unit = {
    if (fresh.nonEmpty) {
      show()
      for (group <- fresh; i <- group.cells.indices) if (!group.isSeen(i)) drawn(group, i, isSeen = false)
      fresh.clear()
    }
    if (isStart && rootsOver > 0 && rootsOver == tree.wanted(0)) {
      if (wholeNs == 0) wholeNs = System.nanoTime()
      // who flies on and on never sees all settled
      isStart = !isDone && (streamer.isAtOnce || System.nanoTime() - wholeNs < CellWorld.longestStartNs)
    }
  }

  private[loading] def takesFailures: Boolean = onFailed != null

  private[loading] def endFrame(): Unit = {
    cameList = WorldStreamer.taken(cameNow, cameList)
    wentList = WorldStreamer.taken(wentNow, wentList)
  }

  private[loading] def tellFailures(): Unit = {
    while (!failures.isEmpty) {
      val failure = failures.poll().nn
      val take = onFailed
      if (take == null) throw ModelLoader.explain(s"the square ${JoinedCells.nameOf(failure.cell)} of ${failure.form}")(failure.why)
      take(failure.cell, failure.form, failure.why)
    }
  }

  /** nothing is to be done that could be */
  private[loading] def isDone: Boolean = !isPlanOld && !isShowOld && !isLeaveOld && nextRoot == tree.waitingRoots.length && nextWaiting == tree.waiting.length && telling.isEmpty &&
    (coming.isEmpty || (streamer.arePartsSettled && !memory.canGrow))

  /** not a file that stands elsewhere too */
  private[loading] def isOwn(thing: PartThing, group: CellGroup): Boolean = thing.isInstanceOf[PartModel] || isJoined(group.level)

  /** a part of a group stands in the scene, or stands anew */
  private[loading] def take(group: CellGroup): Unit = {
    val part = group.part
    if (part != null) {
      val nodes = part.nodes
      if (isJoined(group.level)) {
        val ofCells = nodes.flatMap(_.children)
        for (i <- group.cells.indices) {
          val own = ofCells.filter(_.name == JoinedCells.nameOf(group.cells(i)))
          group.nodes(i) = own
          group.isFailed(i) = own.isEmpty
        }
      }
      else {
        group.nodes(0) = nodes
        group.isFailed(0) = nodes.isEmpty
      }
      if (!group.isOver) group.need = streamer.needOf(part)
      come(group)
    }
  }

  /** a thing of its part could not be made */
  private[loading] def fail(group: CellGroup, why: ModelException): Unit = {
    if (isJoined(group.level) && !group.hasGaps && !group.isOver && onFailed != null) {
      val before = group.part.nn
      before.close()
      group.hasGaps = true
      add(group, before.part.box, ArraySeq(PartModel(placeOf(group))(JoinedCells.model(group.cells, placeOf(group)) { cell =>
        try things(cell, formOf(group.level)) catch {
          case e: Exception =>
            failures.add((cell = cell, form = formOf(group.level), why = e))
            null
        }
      })))
    }
    else failures.add((cell = group.cells(0), form = formOf(group.level), why = why))
  }

  // for the tree

  private[loading] def formOf(level: Int): CellForm = asked(levels - 1 - level)

  /** metres, as things are */
  private[loading] def reachOf(level: Int): Double = if (level == 0) formOf(0).until else formOf(level).until / memory.coarser

  private[loading] def draw(square: CellSquare, isSeen: Boolean): Unit = {
    val group = square.group
    if (group != null) {
      group.isSeen(square.number) = isSeen
      if (group.isThere(square.number)) drawn(group, square.number, isSeen)
    }
  }

  /** nobody needs it any more */
  private[loading] def detach(square: CellSquare): Unit = {
    val group = square.group.nn
    if (square.isThere) {
      if (cameNow.contains(square)) cameNow -= square else wentNow += square
    }
    draw(square, isSeen = false)
    square.group = null
    group.users(square.number) = null
    group.userCount -= 1
    if (group.userCount == 0) close(group)
    isPlanOld = true
  }

  // the loop

  private def isAway(viewpoint: Viewpoint): Boolean = {
    val (at, goes, ahead) = (viewpoint.position, viewpoint.forecast, streamer.secondsAhead)
    val byPlace = Math.abs(at.x - from.x) + Math.abs(at.y - from.y) + Math.abs(at.z - from.z)
    val byWay = Math.abs(at.x + ahead * goes.x - to.x) + Math.abs(at.y + ahead * goes.y - to.y) + Math.abs(at.z + ahead * goes.z - to.z)
    byPlace + byWay > Math.clamp(asked(0).until * CellWorld.shareOfPlan, 1, cells.side)
  }

  private def plan(hasMoved: Boolean): Unit = {
    isPlanOld = false
    // those are begun
    tree.waitingRoots.dropInPlace(nextRoot)
    nextRoot = 0
    tree.plan(from, to, hasMoved)
    nextWaiting = 0
    isShowOld = true
    isLeaveOld = true
    if (memory.fit(tree.wanted, streamer.needOfOthers)) isPlanOld = true
  }

  /** What was told and made finds no room, and nothing else goes: it is given back, and all ends nearer. */
  private def makeRoom(): Unit = {
    memory.grow()
    for (group <- coming.to(ArraySeq) if group.level > 0) {
      for (square <- group.needed) square.group = null
      close(group)
    }
    isPlanOld = true
  }

  private def show(): Unit = if (isShowOld) {
    share.begin(streamer.secondsOfFrame)
    tree.show(share)
    isShowOld = share.wasCut
    isLeaveOld = true
  }

  private def leave(): Unit = if (isLeaveOld) {
    share.begin(streamer.secondsOfFrame)
    tree.leave(share)
    isLeaveOld = share.wasCut
  }

  private def drawn(group: CellGroup, i: Int, isSeen: Boolean): Unit = if (group.isDrawn(i) != isSeen) {
    group.isDrawn(i) = isSeen
    val nodes = group.nodes(i)
    var k = 0
    while (k < nodes.length) {
      streamer.scene.show(nodes(k), isSeen)
      k += 1
    }
  }

  private def beginNext(): Unit = {
    var isGoing = nextRoot < tree.waitingRoots.length || nextWaiting < tree.waiting.length
    while (isGoing) {
      val ofRoots = telling.count(_.level == 0) + coming.count(_.level == 0)
      val ofFiner = telling.length + coming.length - ofRoots
      // many more than tasks, for some wait for a frame or for their turn in the streamer, and not for a core
      val most = 3 * mostTasks
      val hasRoots = nextRoot < tree.waitingRoots.length
      skipHidden()
      val hasFiner = nextWaiting < tree.waiting.length
      if (telling.length >= mostTasks || (!streamer.isAtOnce && ofRoots + ofFiner >= most)) isGoing = false
      // both go on, the coarsest that are far and the finest that are near: none waits for all of the others
      else if (hasRoots && (streamer.isAtOnce || ofRoots <= most / 2)) {
        beginRoots(tree.waitingRoots(nextRoot).at)
        nextRoot += 1
      }
      else if (hasFiner && !(streamer.isAtOnce && ofRoots > 0)) {
        begin(tree.waiting(nextWaiting))
        nextWaiting += 1
      }
      else isGoing = false
    }
  }

  private def beginRoots(at: WorldCell): Unit = {
    val group = new CellGroup(0, CellGrid.keyOf(at), tree.grids(0).within(at))
    groups(0)(group.key) = group
    for ((square, i) <- tree.beginRoots(group.cells).zipWithIndex) attach(square, group, i)
    tell(group)
  }

  private def begin(square: CellSquare): Unit = {
    val grid = tree.grids(square.level)
    val at = grid.groupOf(square.cell)
    val known = groups(square.level).getOrNull(CellGrid.keyOf(at))
    val group = if (known != null) known else new CellGroup(square.level, CellGrid.keyOf(at), grid.within(at))
    attach(square, group, group.cells.indexOf(square.cell))
    if (known == null) {
      groups(square.level)(group.key) = group
      tell(group)
    }
    else if (square.isThere) {
      cameNow += square
      isPlanOld = true
    }
  }

  private def attach(square: CellSquare, group: CellGroup, number: Int): Unit = {
    square.group = group
    square.number = number
    group.users(number) = square
    group.userCount += 1
    answer(square, group)
  }

  /** whoever needs a square of it, before it was told or long after */
  private def answer(square: CellSquare, group: CellGroup): Unit = {
    val answers = group.answers
    if (answers != null) {
      square.answer = answers(square.number)
      square.box = answers(square.number).box
    }
  }

  private def close(group: CellGroup): Unit = {
    group.isDropped = true
    groups(group.level) -= group.key
    coming -= group
    fresh -= group
    if (group.isOver) {
      group.isOver = false
      there(group.level) -= group.isThere.count(isThere => isThere)
      memory.remove(group.level, group.cells.length, group.need)
      if (group.level == 0) rootsOver -= group.cells.length
    }
    val part = group.part
    if (part != null) part.close()
  }

  private def tell(group: CellGroup): Unit = {
    val (cells, level) = (group.cells, group.level)
    val (form, isFirst) = (formOf(level), level == 0 || tree.grids(level - 1).side != tree.grids(level).side)
    val work = new BackgroundWork[CellTold | Null](() => if (group.isDropped) null else {
      val answers = if (isFirst) cells.map(answerOf(_, level)) else null
      val boxes = if (answers == null) cells.map(box) else answers.map(_.box)
      CellTold(boxes.reduce(_.union(_)), answers, things = if (isJoined(level)) null else try things(cells(0), form).filter(_.places.size > 0) catch { case e: Exception => e })
    })
    group.telling = work
    telling += group
    streamer.execute(work)
  }

  private def answerOf(cell: WorldCell, level: Int): CellAnswer = {
    val finer = tree.grids.indexWhere(_.side < cell.side)
    val goesOn = level < levels - 1 && isDivided(cell)
    CellAnswer(box(cell), goesOn, if (goesOn && finer >= 0) tree.grids(finer).within(cell).map(box) else null)
  }

  private def isJoined(level: Int): Boolean = formOf(level).together > 1 || formOf(level).isCached

  private def takeTold(): Unit = {
    var i = 0
    while (i < telling.length) {
      val group = telling(i)
      val work = group.telling.nn
      if (streamer.isAtOnce) {
        work.run()
        work.awaitEnd()
      }
      if (work.isEnded) {
        telling.remove(i)
        group.telling = null
        if (!group.isDropped) {
          takeTold(group, work.result.nn)
          // one by one, however long it takes: what takes the place of what left the scene follows from the order
          if (streamer.isAtOnce && group.level > 0) return
        }
      }
      else i += 1
    }
  }

  private def takeTold(group: CellGroup, result: CellTold | Throwable): Unit = {
    isPlanOld = true
    result match {
      case told: CellTold =>
        group.answers = told.answers
        group.needed.foreach(answer(_, group))
        val things = told.things
        if (things == null) add(group, told.box, ArraySeq(madeTogether(group))) else things match {
          case things: ArraySeq[PartThing @unchecked] => if (things.isEmpty) come(group) else add(group, told.box, things)
          case why: Exception => give(group, why)
        }
      case why: Exception => give(group, why)
      case why: Throwable => throw why
    }
  }

  /** nothing of it will be there */
  private def give(group: CellGroup, why: Exception): Unit = {
    failures.add((cell = group.cells(0), form = formOf(group.level), why = why))
    java.util.Arrays.fill(group.isFailed, true)
    come(group)
  }

  private def madeTogether(group: CellGroup): PartThing = {
    val (cells, place, form) = (group.cells, placeOf(group), formOf(group.level))
    if (form.isCached) {
      val at = s"$key/$form ${form.side}/${cells.head.ix} ${cells.head.iz} to ${cells.last.ix} ${cells.last.iz}"
      PartFile(ModelSource(at, version = 1)(_ => JoinedCells.model(cells, place)(things(_, form))), place)
    }
    else PartModel(place)(JoinedCells.model(cells, place)(things(_, form)))
  }

  /** the middle of its squares, those too that the world has not */
  private def placeOf(group: CellGroup): Placement = {
    val at = tree.grids(group.level).groupOf(group.cells(0))
    Placement.at(at.middleX, 0, at.middleZ)
  }

  private def add(group: CellGroup, box: Pga3dAABB, things: ArraySeq[PartThing]): Unit = {
    val part = new WorldPart(s"$key, ${formOf(group.level)} ${JoinedCells.nameOf(group.cells(0))}", box, things*)
    group.part = streamer.add(part, rule = null, CellOwner(this, group))
    if (!coming.contains(group)) coming += group
  }

  private def come(group: CellGroup): Unit = {
    for (i <- group.cells.indices) {
      group.isThere(i) = !group.isFailed(i)
      group.isDrawn(i) = true
    }
    if (!group.isOver) {
      group.isOver = true
      coming -= group
      there(group.level) += group.isThere.count(isThere => isThere)
      memory.add(group.level, group.cells.length, group.need)
      if (group.level == 0) rootsOver += group.cells.length
    }
    for (square <- group.needed if square.isThere) {
      cameNow += square
      if (square.level == 0 && !square.isOpen) group.isSeen(square.number) = true
    }
    fresh += group
    isShowOld = true
    isPlanOld = true
  }

  /** Past those whose place is a hole yet. When it is none all is planned anew, and they are begun then. */
  private def skipHidden(): Unit = {
    def isHidden(square: CellSquare): Boolean = !square.root.isThere && !square.root.isFailed

    while (nextWaiting < tree.waiting.length && isHidden(tree.waiting(nextWaiting))) nextWaiting += 1
  }
}


object CellWorld {
  given CanEqual[CellWorld | Null, Null] = CanEqual.derived

  /** level ground at height 0, with what stands on it to 50 m */
  def flat(cell: WorldCell): Pga3dAABB = Pga3dAABB(Pga3dPoint(cell.west, 0, cell.north), Pga3dPoint(cell.east, 50, cell.south))

  /** of the distance to which the finest is wanted: who has gone so far may want something else */
  private inline val shareOfPlan = 0.02
  private val cores = Runtime.getRuntime.nn.availableProcessors
  /** 30 made a city of 5000 squares no sooner than 10, and the loop waited for the memory they took and for a core: frames of 0.3 to 0.6 s */
  private val tasksOfStart = Math.clamp(cores - 2, 1, 10)
  private val tasksOfFlight = Math.max(1, cores / 4)
  private inline val longestStartNs = 90_000_000_000L

  private def requireInOrder(cells: CellRange, forms: ArraySeq[CellForm]): Unit = {
    require(forms.nonEmpty, "a world of cells needs a form at least")
    require(forms.head.side == cells.side, s"the cells of the world are of ${cells.side} m, and its finest form is of ${forms.head.side} m")
    for ((finer, coarser) <- forms.zip(forms.tail)) {
      val times = coarser.side / finer.side
      require(times >= 1 && times == Math.rint(times), s"a square of ${coarser.side} m is not divided into squares of ${finer.side} m: forms go from the finest to the coarsest, each side a multiple of the one before")
      require(finer.until < coarser.until, s"$finer is wanted to ${finer.until} m and the coarser $coarser to ${coarser.until} m, not farther")
    }
    require(forms.map(_.copy(until = 1)).distinct.length == forms.length, "two forms that differ in how far they are wanted alone cannot be told apart by who makes them: give them a `name`")
  }
}
