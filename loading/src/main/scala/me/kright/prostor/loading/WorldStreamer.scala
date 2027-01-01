package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.importer.{ImportSettings, ModelCache, ModelSource}
import me.kright.prostor.model.ModelException
import me.kright.prostor.scene.{Scene, SceneLimits, SceneNode}
import me.kright.prostor.vulkan.VulkanDevice

import java.nio.file.Path
import java.util.concurrent.{Executor, RejectedExecutionException}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** A world that is larger than the memory: its parts come into the scene and leave it, finer near the viewer and coarser far away, within the limits of the scene. A program lists
 * them once, then calls [[follow]] in each frame. All is for the thread that changes the scene; it is closed before the scene.
 *
 * @param cache    of prepared models; null for a world without files
 * @param executor reads and prepares, up to [[mostTasks]] models at once, and reckons what is wanted
 * @param isAtOnce [[follow]] returns when all that is wanted is there, so two runs are the same
 * @param tell     hears once that the memory is short, with the name of the limit
 * @param readers  of files
 * @param maxImageBytes of one model, as of [[ImportSettings]] */
final class WorldStreamer(private[loading] val scene: Scene, val limits: SceneLimits, cache: ModelCache | Null, executor: Executor, private[loading] val isAtOnce: Boolean = false, tell: String => Unit = System.err.println(_),
                          private[loading] val readers: ModelReaders = new ModelReaders(), maxImageBytes: Long = ImportSettings.defaultImageBytes)
                         (using VulkanDevice) extends AutoCloseable {
  /** how fine a part has to be that has no rule of its own */
  var rule: StreamRule = new GrainByPixels()
  /** Things come for the nearest place that `Viewpoint.forecast` leads to in this time. */
  var secondsAhead = 2.0
  /** Of the loop, in each frame; more while a [[CellWorld]] in it asks for more. What does not fit waits for the next frame, but one thing goes on in any case, however long it takes. */
  var mostSeconds = 0.0005
  /** models that are read at once; more while a [[CellWorld]] in it asks for more */
  var mostTasks = 4

  private val parts = mutable.LinkedHashSet[StreamedPart]()
  private val files = mutable.HashMap[ModelSource, StreamedThing]()
  /** of the parts, each once */
  private val things = mutable.LinkedHashSet[StreamedThing]()
  private var areListsOld = true
  private val cellWorlds = ArrayBuffer[CellWorld]()
  private val followers = ArrayBuffer[() => Unit]()
  /** of these: parts that have come since they were told so */
  private val cameToCells = ArrayBuffer[StreamedPart]()

  private val planner = new WorldPlanner(scene, limits)
  private var planning: BackgroundWork[Unit] | Null = null
  /** something has changed since the last plan was begun */
  private var isTouched = true
  private var framesSincePlan = 0
  private var nextLoad = 0
  private var nextStand = 0
  private var nextGo = 0
  private var nextClose = 0
  private var isPlanTaken = true

  private val trims = if (cache == null) null else new CacheTrims(cache, executor, tell)
  private val tasks = ArrayBuffer[StreamTask]()
  /** with something to show */
  private val ready = new java.util.ArrayDeque[StreamedThing]()
  private val failed = new java.util.ArrayDeque[StreamedThing]()
  private var onFailed: ((StreamedPart, ModelException) => Unit) | Null = null
  private val cameNow, wentNow = ArrayBuffer[StreamedPart]()
  private var cameList, wentList: ArraySeq[StreamedPart] = ArraySeq.empty
  private var factor = 1.0
  private var needOfRest = SceneNeed.zero
  private var missingCount = 0
  /** by the last plan, of nearly this place */
  private var isPlanSettled = false
  private var isAllThere = false
  /** where the viewer was when a load had to be done without */
  private var yieldedAt: Pga3dPoint | Null = null
  private var isShortTold = false
  private var isClosed = false

  /** It comes when it is wanted. A box that is empty is refused.
   *
   * @param rule its own, in place of that of the world */
  def add(part: WorldPart, rule: StreamRule | Null = null): StreamedPart = add(part, rule, owner = null)

  /** @param owner by whom it is always wanted */
  private[loading] def add(part: WorldPart, rule: StreamRule | Null, owner: CellOwner | Null): StreamedPart = {
    requireOpen()
    val added = new StreamedPart(part, part.stands.map(thingOf), rule, owner, this)
    for (thing <- added.things.distinct) {
      thing.userCount += 1
      things += thing
    }
    if (owner != null) for (i <- part.stands.indices) added.things(i).isOfCells = owner.world.isOwn(part.stands(i), owner.group)
    parts += added
    areListsOld = true
    touch()
    added
  }

  /** those that were added and not closed, in this order */
  def all: ArraySeq[StreamedPart] = ArraySeq.from(parts)

  /** All nodes of these are new in the scene since the last [[follow]]: the time to hang lamps on them, which go with them. */
  def arrived: ArraySeq[StreamedPart] = cameList

  /** whose nodes were taken out of it by the last [[follow]] */
  def left: ArraySeq[StreamedPart] = wentList

  /** How many parts are wanted and have nothing in the scene yet: holes in the world. */
  def missing: Int = missingCount

  /** Nothing more is to come: all that is wanted is there, squares of a [[CellWorld]] too, as fine as it is wanted or as it can be, and what was on its way for parts that were
   * closed meanwhile has ended and is gone. For a loading screen, before a race or after a jump. */
  def isSettled: Boolean = isAllThere && {
    var i = 0
    while (i < cellWorlds.length && cellWorlds(i).isDone) i += 1
    i == cellWorlds.length
  }

  /** [[isSettled]] but for squares that are not parts yet */
  private[loading] def arePartsSettled: Boolean = isAllThere

  /** By how much farther all is than it is for its fineness, for the limits are too small for what is wanted; 1 when all is well. */
  def coarser: Double = factor

  /** `take` gets what cannot be read or made, in place of who calls [[follow]], but for parts that have a taker of their own. The rest of the part stands, and [[StreamedPart.remake]] tries again. */
  def onFailure(take: (StreamedPart, ModelException) => Unit): this.type = {
    onFailed = take
    this
  }

  /** Once a frame, before it is drawn: what has been read by now is drawn from here on, and what is wanted from this place is begun.
   *
   * @throws ModelException for a file that cannot be read, one a call, unless [[onFailure]] takes it */
  def follow(viewpoint: Viewpoint): Unit = {
    requireOpen()
    var goesOn = turn(viewpoint)
    while (isAtOnce && goesOn && !isSettled) goesOn = turn(viewpoint)
    cameList = WorldStreamer.taken(cameNow, cameList)
    wentList = WorldStreamer.taken(wentNow, wentList)
    if (trims != null && files.nonEmpty) trims.update(isQuiet = isSettled)
    var i = 0
    while (i < cellWorlds.length) {
      cellWorlds(i).endFrame()
      i += 1
    }
    i = 0
    while (i < followers.length) {
      followers(i)()
      i += 1
    }
    tellFailures()
    i = 0
    while (i < cellWorlds.length) {
      cellWorlds(i).tellFailures()
      i += 1
    }
  }

  /** `take` is called at the end of each [[follow]], whoever calls it, with [[arrived]] and [[left]] of it: for a brick that keeps up with what it has put into the world of a program, where others follow too.
   *
   * @return closed, it is called no more */
  def onFollow(take: () => Unit): AutoCloseable = {
    requireOpen()
    followers += take
    () => followers -= take
  }

  /** @return whether the parts wait for nothing: memory that was given back is free a frame later, and no turn before that brings more */
  private def turn(viewpoint: Viewpoint): Boolean = {
    var i = 0
    while (i < cellWorlds.length) {
      cellWorlds(i).begin(viewpoint)
      i += 1
    }
    stream(viewpoint)
    val waitsForNothing = isAllThere
    giveToCells()
    i = 0
    while (i < cellWorlds.length) {
      cellWorlds(i).end()
      i += 1
    }
    waitsForNothing
  }

  private def stream(viewpoint: Viewpoint): Unit = {
    framesSincePlan += 1
    endTasks()
    takePlan()
    val untilNs = System.nanoTime() + (secondsOfFrame * 1e9).toLong
    if (step()) while (System.nanoTime() < untilNs && step()) ()
    beginTasks()
    beginPlan(viewpoint)
    if (isAtOnce) settle(viewpoint)
    // the planner does not know of things whose parts were closed
    isAllThere = isPlanSettled && !isTouched && tasks.isEmpty && !isAway(viewpoint, WorldStreamer.metresOfJump)
  }

  /** what has failed first, for of that something else may be made */
  private def giveToCells(): Unit = {
    var i = 0
    while (i < failed.size) {
      val thing = failed.poll().nn
      // what several parts have is told once, of the first of them
      val part = if (thing.isOfCells) parts.find(_.things.contains(thing)).orNull else null
      val (owner, why) = (if (part == null) null else part.owner, thing.failure)
      if (owner != null && why != null) owner.world.fail(owner.group, why) else {
        failed.add(thing)
        i += 1
      }
    }
    if (cameToCells.nonEmpty) {
      val came = ArraySeq.from(cameToCells)
      cameToCells.clear()
      for (part <- came) {
        val owner = part.owner
        if (owner != null && part.isStanding) owner.world.take(owner.group)
      }
    }
  }

  /** Waits for what is being read; all that it has brought leaves the scene. */
  override def close(): Unit = if (!isClosed) {
    for (cells <- cellWorlds.to(ArraySeq)) cells.close()
    isClosed = true
    val plan = planning
    if (plan != null) {
      plan.stop()
      plan.awaitEnd()
    }
    tasks.foreach(_.work.stop())
    tasks.foreach(_.work.awaitEnd())
    for (task <- tasks) {
      task.work.result match {
        case made: StreamTask.Result if made.model ne task.thing.held => made.model.close()
        case _ => ()
      }
      // its parts may be closed, and it is none of `things` then
      closeModels(task.thing)
    }
    ready.forEach(closeModels(_))
    things.foreach(closeModels)
  }

  /** what is wanted may be something else than it was */
  private[loading] def touch(): Unit = {
    isTouched = true
    isAllThere = false
  }

  private[loading] def secondsOfFrame: Double = {
    var most = mostSeconds
    var i = 0
    while (i < cellWorlds.length) {
      most = Math.max(most, cellWorlds(i).mostSeconds)
      i += 1
    }
    most
  }

  private[loading] def join(cells: CellWorld): Unit = {
    requireOpen()
    cellWorlds += cells
  }

  private[loading] def leave(cells: CellWorld): Unit = cellWorlds -= cells

  /** what all wants that is not of a [[CellWorld]] alone, and is of the scene, by the last plan */
  private[loading] def needOfOthers: SceneNeed = needOfRest

  /** of a part that stands, for itself and not for others that have the same files */
  private[loading] def needOf(part: StreamedPart): SceneNeed = {
    var sum = SceneNeed.zero
    for (i <- part.things.indices) {
      val thing = part.things(i)
      val held = thing.held
      val size = if (held == null || !thing.isShown) null else held.sizeAt(GrainStep.grainOf(thing.shownStep))
      if (size != null) {
        val objects = size.objects.toLong * part.part.stands(i).places.size
        sum += (if (thing.isOfCells) SceneNeed(size.geometry, size.inScene.imageBytes, objects, size.materials) else SceneNeed.zero.copy(objects = objects.toDouble))
      }
    }
    sum
  }

  private[loading] def remove(part: StreamedPart): Unit = if (!isClosed && parts.remove(part)) {
    if (part.isStanding) takeOut(part)
    for (thing <- part.things.distinct) {
      thing.userCount -= 1
      if (thing.userCount == 0) {
        things -= thing
        val source = thing.source
        if (source != null) files -= source
        if (!thing.isBusy) closeModels(thing)
      }
    }
    areListsOld = true
    touch()
  }

  private def requireOpen(): Unit = if (isClosed) throw new IllegalStateException("the world is closed")

  private def thingOf(thing: PartThing): StreamedThing = thing match {
    case of: PartFile =>
      val models = cache
      if (models == null) throw new IllegalArgumentException(s"${of.model} is to stream, and a world of files needs a cache of prepared models: `cache` of ProstorApp")
      val source = of.model match {
        case file: Path => readers.source(file)
        case source: ModelSource => source
      }
      files.getOrElseUpdate(source, new StreamedThing(source)(() => LeveledModel.open(source, models, scene, executor, maxImageBytes)))
    case of: PartModel => new StreamedThing(source = null)(() => new MadeModel(of.make, SceneImport.settings(scene, maxImageBytes), if (cache == null) null else cache.images, scene, executor))
  }

  // the loop, in the order of a frame

  private def endTasks(): Unit = {
    var i = 0
    while (i < tasks.length) {
      val task = tasks(i)
      if (task.work.isEnded) {
        tasks.remove(i)
        end(task)
        touch()
      } else i += 1
    }
  }

  private def end(task: StreamTask): Unit = {
    val thing = task.thing
    // none is stopped before the world is closed
    task.work.result.nn match {
      case made: StreamTask.Result =>
        val isNew = made.model ne thing.held
        if (thing.userCount == 0) {
          if (isNew) made.model.close()
          closeModels(thing)
        }
        else if (made.isPrepared) {
          thing.next = made.model
          thing.nextStep = task.step
          ready.add(thing)
        }
        else {
          if (isNew && thing.held == null) thing.held = made.model
          else if (isNew) made.model.close()
          if (made.isRefused) thing.refuse(task.wanted)
          thing.isBusy = false
        }
      case why: Throwable =>
        thing.isBusy = false
        thing.failure = ModelLoader.explain(thing.name)(why)
        if (thing.userCount == 0) closeModels(thing) else failed.add(thing)
    }
  }

  private def takePlan(): Unit = {
    val plan = planning
    if (plan != null && plan.isEnded) {
      planning = null
      plan.result match {
        case why: Throwable => throw why
        case _ => ()
      }
      isPlanTaken = false
      nextLoad = 0
      nextStand = 0
      nextGo = 0
      nextClose = 0
      factor = planner.coarser
      needOfRest = planner.rest
      missingCount = planner.missing
      isPlanSettled = planner.isSettled
      if (planner.yieldWhenStuck()) {
        yieldedAt = planner.from
        touch()
      }
      if (factor > 1 && !isShortTold) {
        isShortTold = true
        tell(f"the world takes more than `sceneLimits` allow: too little `${planner.shortOf}`, so all of it is as if $factor%.1f times farther, `coarser` of the world; this is said once")
      }
    }
  }

  /** the next change of the scene
   *
   * @return whether there was one */
  private def step(): Boolean = {
    val thing = ready.poll()
    if (thing != null) {
      show(thing)
      true
    }
    else if (planning != null || isPlanTaken) false
    else if (nextGo < planner.goes.length) {
      val part = planner.goes(nextGo)
      nextGo += 1
      if (part.isStanding && !part.isKept) {
        takeOut(part)
        wentNow += part
        touch()
      }
      true
    }
    else if (nextClose < planner.closes.length) {
      val unused = planner.closes(nextClose)
      nextClose += 1
      if (unused.standing.isEmpty && !unused.isBusy) {
        closeModels(unused)
        touch()
      }
      true
    }
    else if (nextStand < planner.stands.length) {
      val part = planner.stands(nextStand)
      nextStand += 1
      if (!part.isStanding && parts.contains(part) && part.things.forall(_.isReady)) stand(part)
      true
    }
    else false
  }

  private def show(thing: StreamedThing): Unit = {
    val (before, next) = (thing.held, thing.next.nn)
    if (thing.userCount == 0) {
      if (next ne before) next.close()
      closeModels(thing)
    }
    else {
      next.show()
      thing.held = next
      thing.shownStep = thing.nextStep
      if (next ne before) {
        thing.standing.foreach(standAnew)
        if (before != null) before.close()
        thing.failure = null
      }
    }
    thing.next = null
    thing.isBusy = false
    touch()
  }

  /** All of it, though one model is another: what a program hangs on the nodes of who has [[arrived]] must not come twice on some. */
  private def standAnew(part: StreamedPart): Unit = {
    for (i <- part.things.indices if part.things(i).isShown) {
      val before = part.standing(i)
      if (before != null) scene.remove(before)
      part.standing(i) = nodeOf(part, i)
    }
    came(part)
  }

  private def came(part: StreamedPart): Unit = {
    if (!cameNow.contains(part)) cameNow += part
    if (part.owner != null && !cameToCells.contains(part)) cameToCells += part
  }

  private def stand(part: StreamedPart): Unit = {
    for (i <- part.things.indices) {
      val thing = part.things(i)
      if (thing.isShown) part.standing(i) = nodeOf(part, i)
      thing.standing += part
      thing.standingCount = thing.standing.size
    }
    part.isStanding = true
    missingCount -= 1
    came(part)
    touch()
  }

  private def nodeOf(part: StreamedPart, i: Int): SceneNode = {
    // the scene moves its own
    val places = FlatArray.from(part.part.stands(i).places)
    scene.add(part.things(i).held.nn.model.nn, places)
  }

  private def takeOut(part: StreamedPart): Unit = {
    for (i <- part.things.indices) {
      val (thing, node) = (part.things(i), part.standing(i))
      if (node != null) scene.remove(node)
      part.standing(i) = null
      thing.standing -= part
      thing.standingCount = thing.standing.size
    }
    part.isStanding = false
    cameNow -= part
  }

  private def closeModels(thing: StreamedThing): Unit = {
    val (held, next) = (thing.held, thing.next)
    if (next != null && (next ne held)) next.close()
    if (held != null) held.close()
    thing.next = null
    thing.held = null
    thing.shownStep = GrainStep.none
  }

  private def beginTasks(): Unit = if (planning == null && !isPlanTaken) {
    val most = cellWorlds.foldLeft(mostTasks)((most, cells) => Math.max(most, cells.mostTasks))
    while (nextLoad < planner.loads.length && tasks.length < most) {
      val load = planner.loads(nextLoad)
      nextLoad += 1
      val thing = load.thing
      if (thing.userCount > 0 && !thing.isBusy && thing.failure == null) {
        thing.isBusy = true
        thing.comes = load.comes
        val task = new StreamTask(thing, load.step, load.wanted, isAnew = thing.isStale, scene, limits)
        thing.isStale = false
        tasks += task
        execute(task.work)
      }
    }
    // side by side, and all of them before anything else looks at the scene
    if (isAtOnce) for (task <- tasks) {
      task.work.run()
      task.work.awaitEnd()
    }
  }

  private def beginPlan(viewpoint: Viewpoint): Unit = if (planning == null && isPlanDue(viewpoint)) {
    if (areListsOld) {
      planner.parts = ArraySeq.from(parts)
      planner.things = ArraySeq.from(things)
      areListsOld = false
    }
    if (isTouched || isAway(viewpoint, WorldStreamer.metresOfJump)) isPlanSettled = false
    val yielded = yieldedAt
    if (yielded != null && (viewpoint.position - yielded).norm > WorldStreamer.metresOfJump) {
      yieldedAt = null
      planner.startAnew()
    }
    planner.from = viewpoint.position
    planner.to = viewpoint.position + viewpoint.forecast * secondsAhead
    planner.pixelAngle = viewpoint.pixelAngle
    planner.rule = rule
    planner.reserved = onTheWay
    isTouched = false
    framesSincePlan = 0
    val plan = new BackgroundWork[Unit](() => planner.run())
    planning = plan
    if (isAtOnce) plan.run() else execute(plan)
  }

  /** what is read and not shown yet too: it is nobody else's */
  private def onTheWay: SceneSize = {
    var sum = SceneSize.zero
    tasks.foreach(task => sum += task.thing.comes)
    ready.forEach(thing => sum += thing.comes)
    sum
  }

  private def isPlanDue(viewpoint: Viewpoint): Boolean = {
    // what is planned is done first, or a plan would be reckoned from what is half done
    val isDone = isPlanTaken || (nextGo == planner.goes.length && nextClose == planner.closes.length && nextStand == planner.stands.length)
    isDone && (isAtOnce || isTouched || framesSincePlan >= WorldStreamer.mostFramesOfPlan || isAway(viewpoint, WorldStreamer.metresOfPlan))
  }

  /** by so much from where the last plan was begun for */
  private def isAway(viewpoint: Viewpoint, metres: Double): Boolean = {
    val (at, goes) = (viewpoint.position, viewpoint.forecast)

    def isFar(from: Pga3dPoint, ahead: Double): Boolean =
      Math.abs(at.x + ahead * goes.x - from.x) + Math.abs(at.y + ahead * goes.y - from.y) + Math.abs(at.z + ahead * goes.z - from.z) > metres

    isFar(planner.from, ahead = 0) || isFar(planner.to, secondsAhead)
  }

  private[loading] def execute(work: BackgroundWork[?]): Unit = try executor.execute(work) catch {
    case e: RejectedExecutionException => work.refuse(e)
  }

  private def settle(viewpoint: Viewpoint): Unit = {
    var isGoing = true
    while (isGoing) {
      endTasks()
      takePlan()
      isGoing = false
      while (step()) isGoing = true
      val before = nextLoad
      beginTasks()
      isGoing ||= nextLoad != before
      if (isGoing) beginPlan(viewpoint)
      isGoing ||= planning != null
    }
  }

  private def tellFailures(): Unit = while (!failed.isEmpty) {
    val thing = failed.poll().nn
    val part = parts.find(_.things.contains(thing)).orNull
    val why = thing.failure
    if (part != null && why != null) {
      val (ofPart, ofAll, owner) = (part.onFailed, onFailed, part.owner)
      if (ofPart != null) ofPart(why)
      else if (owner != null && owner.world.takesFailures) owner.world.fail(owner.group, why)
      else if (ofAll != null) ofAll(part, why)
      else throw why
    }
  }
}


object WorldStreamer {
  /** though nobody moves: others may take of the limits */
  private inline val mostFramesOfPlan = 64
  private inline val metresOfPlan = 1.0
  /** what was there before it says nothing of what is there now */
  private inline val metresOfJump = 100.0

  given CanEqual[WorldStreamer | Null, Null] = CanEqual.derived

  /** what has gathered, as a list; the same empty one while there is nothing */
  private[loading] def taken[T](from: ArrayBuffer[T], before: ArraySeq[T]): ArraySeq[T] =
    if (from.isEmpty) (if (before.isEmpty) before else ArraySeq.untagged.empty) else {
      val list = ArraySeq.untagged.from(from)
      from.clear()
      list
    }
}
