package me.kright.prostor.loading

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scene.{GeometrySize, Scene, SceneLimits}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Reckons beside the loop what of a world is wanted, and what is to be done next for it. One plan at a time: what it is asked by is written before [[run]], and what it
 * answers is read after it. It changes nothing of the world. */
private[loading] final class WorldPlanner(scene: Scene, limits: SceneLimits) {
  // what it is asked by
  var parts: ArraySeq[StreamedPart] = ArraySeq.empty
  var things: ArraySeq[StreamedThing] = ArraySeq.empty
  var from: Pga3dPoint = Pga3dPoint(0, 0, 0)
  var to: Pga3dPoint = from
  var pixelAngle = 0.0
  var rule: StreamRule = new GrainByPixels()
  /** for loads that are on their way */
  var reserved: SceneSize = SceneSize.zero
  /** of the room that is filled when all is well; less when loads were refused for holes, and nothing was left to go */
  private var share = 1.0

  /** what gets coarser for others first, then the most urgent */
  val loads: ArrayBuffer[PlannedLoad] = ArrayBuffer()
  /** to come into the scene, the nearest first */
  val stands: ArrayBuffer[StreamedPart] = ArrayBuffer()
  /** to leave it, the farthest first */
  val goes: ArrayBuffer[StreamedPart] = ArrayBuffer()
  /** that nobody needs */
  val closes: ArrayBuffer[StreamedThing] = ArrayBuffer()
  /** the factor on all distances by which the world fits */
  var coarser = 1.0
  /** parts that are wanted and do not stand */
  var missing = 0
  var isSettled = false
  /** what is wanted, though there is no room, and nothing on its way that would make any */
  private var stuckOn: StreamedThing | Null = null
  /** which of the limits `coarser` is for */
  var shortOf = ""

  /** what is wanted that is not of the squares of a [[CellWorld]] alone, and what is not of the world */
  var rest: SceneNeed = SceneNeed.zero

  private val sum = new WorldSum
  private var others = SceneSize.zero
  private var otherObjects, otherMaterials = 0L
  /** beside what is there and what is on its way */
  private var left = SceneSize.zero

  /** After a plan that nothing can be done for: all gets coarser by the next one, and when that is over, the thing is given up as it is.
   *
   * @return whether there was such a thing */
  def yieldWhenStuck(): Boolean = {
    val thing = stuckOn
    if (thing != null) {
      if (share > WorldPlanner.leastShare) share *= WorldPlanner.shareWhenStuck else thing.giveUp(thing.wantedStep)
    }
    thing != null
  }

  /** the holes are others by now */
  def startAnew(): Unit = {
    share = 1
    things.foreach(_.forgetRefusals())
  }

  def run(): Unit = {
    loads.clear()
    stands.clear()
    goes.clear()
    closes.clear()
    val way = new WayAhead(from, to)
    parts.foreach(part => part.distance = way.distanceTo(part.part.box))
    findOthers()
    choose()

    for (thing <- things if thing.held != null && !thing.isBusy && thing.wantedStep == GrainStep.none && thing.standingCount == 0) closes += thing
    stands ++= parts.filter(part => part.isWanted && !part.isStanding && part.things.forall(_.isReady)).sortBy(_.distance).take(WorldPlanner.mostStands)
    missing = parts.count(part => part.isWanted && !part.isStanding)
    val isLacking = planLoads()
    isSettled = loads.isEmpty && stands.isEmpty && !isLacking && !things.exists(_.isBusy)
  }

  /** what of the limits is taken by models that are not of the world */
  private def findOthers(): Unit = {
    sum.clear()
    for (thing <- things) {
      val size = thing.sizeAt(thing.shownStep)
      if (size != null) sum.add(size)
    }
    for (part <- parts if part.isStanding) sum.objects += part.objectCount
    val (geometry, images) = (scene.geometry, scene.images)
    others = WorldPlanner.atLeastZero(SceneSize(geometry.taken - geometry.returning, images.taken - images.returning) - reserved - sum.size)
    otherObjects = Math.max(0, scene.objectsTaken - sum.objects)
    otherMaterials = Math.max(0, scene.materialsTaken - sum.materials)
  }

  /** grains for all, coarser and nearer by one factor until they fit */
  private def choose(): Unit = {
    coarser = 1
    var lack = lackAt(coarser)
    rest = needOfRest()
    shortOf = lack
    for (thing <- things if thing.wantedStep == GrainStep.none) thing.forgetSizes()
    while (lack != "" && coarser < WorldPlanner.mostCoarser) {
      coarser *= Math.sqrt(2)
      lack = lackAt(coarser)
    }
  }

  /** after [[lackAt]] */
  private def needOfRest(): SceneNeed = {
    val ofRest = new WorldSum
    for (part <- parts if part.isWanted && part.owner == null) ofRest.objects += part.objectCount
    for (thing <- things if !thing.isOfCells) {
      val size = thing.sizeAt(thing.wantedStep)
      if (size != null) ofRest.add(size)
    }
    val size = ofRest.size + others
    SceneNeed(size.geometry, size.imageBytes, ofRest.objects + otherObjects, ofRest.materials + otherMaterials)
  }

  /** @return which of the limits is too small for it */
  private def lackAt(factor: Double): String = {
    for (thing <- things) {
      thing.wantedStep = GrainStep.none
      thing.nearest = Double.PositiveInfinity
    }
    sum.clear()
    for (part <- parts) {
      val grain = grainOf(part, part.distance * factor)
      part.isWanted = !grain.isInfinite
      if (part.isWanted) {
        for (i <- part.things.indices) {
          val thing = part.things(i)
          thing.wantedStep = Math.min(thing.wantedStep, GrainStep.of(grain / part.scales(i)))
          thing.nearest = Math.min(thing.nearest, part.distance)
        }
        sum.objects += part.objectCount
      }
    }
    for (thing <- things) {
      val size = thing.sizeAt(thing.wantedStep)
      if (size != null) sum.add(size)
    }

    val all = sum.size + others
    if (!all.geometry.isWithin(WorldPlanner.part(limits.geometry, share * WorldPlanner.fullGeometry))) "geometryBytes"
    else if (all.imageBytes > share * WorldPlanner.fullImages * limits.imageBytes) "imageBytes"
    else if (sum.objects + otherObjects > limits.objects) "objects"
    else if (sum.materials + otherMaterials > limits.materials) "materials"
    else ""
  }

  private def grainOf(part: StreamedPart, distance: Double): Double = if (part.isKept) 0 else {
    val own = part.rule
    val grain = (if (own == null) rule else own).grain(part.part, distance, pixelAngle)
    // its owner closes it when it is not wanted
    if (part.owner != null && grain.isInfinite) distance * pixelAngle else grain
  }

  /** @return whether something has to wait for room */
  private def planLoads(): Boolean = {
    stuckOn = null
    val (geometry, images) = (scene.geometry, scene.images)
    val returning = SceneSize(geometry.returning, images.returning)
    left = SceneSize(WorldPlanner.part(limits.geometry, WorldPlanner.brimGeometry) - geometry.taken, limits.imageBytes - images.taken) - reserved
    val wanted = things.filter(isToLoad).sortBy(urgency)

    var i = 0
    var isLacking = false
    while (i < wanted.size && loads.size < WorldPlanner.mostLoads && !isLacking) {
      val thing = wanted(i)
      val step = if (thing.isShown) thing.wantedStep else GrainStep.coarsest
      val comes = comesOf(thing, step)
      // where the sum has said yes and the scene no, only more room has longer holes
      val room = comes + WorldPlanner.roomFor(limits, thing.refusalsAt(thing.wantedStep) * WorldPlanner.shareOfRefusal)
      isLacking = !room.isWithin(left)
      if (isLacking) {
        val hasFreed = makeRoom(room, returning)
        if (!hasFreed && loads.isEmpty && returning == SceneSize.zero && !things.exists(_.isBusy)) stuckOn = thing
      } else {
        loads += PlannedLoad(thing, step, thing.wantedStep, comes)
        left -= comes
      }
      i += 1
    }
    if (goes.isEmpty) goUnderCounts()
    isLacking
  }

  private def isToLoad(thing: StreamedThing): Boolean = !thing.isBusy && thing.failure == null && thing.wantedStep != GrainStep.none && !thing.isGivenUp(thing.wantedStep) &&
    (!thing.isShown || thing.isStale || (thing.wantedStep < thing.shownStep && thing.differs(thing.wantedStep, thing.shownStep)))

  /** the smaller, the sooner: what is not there by its distance, then what is asked for anew, then by how much too coarse it is */
  private def urgency(thing: StreamedThing): (Int, Double) =
    if (!thing.isShown) (Int.MinValue, thing.nearest)
    else if (thing.isStale) (Int.MinValue + 1, thing.nearest)
    else (thing.wantedStep - thing.shownStep, thing.nearest)

  private def comesOf(thing: StreamedThing, step: Int): SceneSize = {
    val held = thing.held
    if (held == null) SceneSize.zero
    else if (thing.isStale && thing.isShown) {
      val size = held.sizeAt(GrainStep.grainOf(step))
      if (size == null) SceneSize.zero else size.inScene
    }
    else held.costOf(GrainStep.grainOf(step)).comes
  }

  /** Parts that are not wanted go, then what is finer than it has to be gets coarser, till there will be room for `comes`.
   *
   * @return whether something will be free */
  private def makeRoom(comes: SceneSize, returning: SceneSize): Boolean = {
    var free = left + returning
    var hasFreed = false
    things.foreach(_.goingCount = 0)
    for (part <- spareParts if !comes.isWithin(free)) {
      goes += part
      hasFreed = true
      for (thing <- part.things.distinct) {
        thing.goingCount += 1
        val size = thing.sizeAt(thing.shownStep)
        if (size != null && thing.goingCount == thing.standingCount && thing.wantedStep == GrainStep.none) free += size.inScene
      }
    }
    val tooFine = things.filter(thing => !thing.isBusy && thing.isShown && thing.failure == null && thing.wantedStep != GrainStep.none && thing.refusalsAt(thing.wantedStep) == 0 &&
      thing.wantedStep >= thing.shownStep + WorldPlanner.stepsToSpare && thing.differs(thing.wantedStep, thing.shownStep)).sortBy(thing => thing.shownStep - thing.wantedStep)
    val coarsened = ArrayBuffer[PlannedLoad]()
    for (thing <- tooFine if !comes.isWithin(free)) {
      val cost = thing.held.nn.costOf(GrainStep.grainOf(thing.wantedStep))
      if (cost.comes.isWithin(left)) {
        coarsened += PlannedLoad(thing, thing.wantedStep, thing.wantedStep, cost.comes)
        left -= cost.comes
        free = free - cost.comes + cost.goes
        hasFreed = true
      }
    }
    loads.prependAll(coarsened)
    hasFreed
  }

  /** the farthest first */
  private def spareParts: ArraySeq[StreamedPart] = parts.filter(part => part.isStanding && !part.isWanted).sortBy(-_.distance)

  /** Parts that are not wanted go before a table of the scene would have to grow. */
  private def goUnderCounts(): Unit = {
    var (objects, materials) = (otherObjects + stands.iterator.map(_.objectCount).sum, otherMaterials)
    for (part <- parts if part.isStanding) objects += part.objectCount
    for (thing <- things) {
      val size = thing.sizeAt(if (thing.isShown) thing.shownStep else thing.wantedStep)
      if (size != null) materials += size.materials
    }
    val spare = spareParts.iterator
    while ((objects > limits.objects || materials > limits.materials) && spare.hasNext) {
      val part = spare.next()
      goes += part
      objects -= part.objectCount
      for (thing <- part.things.distinct if thing.standingCount == 1 && thing.wantedStep == GrainStep.none) {
        val size = thing.sizeAt(GrainStep.coarsest)
        if (size != null) materials -= size.materials
      }
    }
  }
}


private[loading] object WorldPlanner {
  /** of the limits, for a world that stands: a pool of geometry has holes, and an image that is replaced is there twice for a moment */
  private inline val fullGeometry = 0.85
  private inline val fullImages = 0.9
  /** for a moment, while the finer and the coarser are both there */
  private inline val brimGeometry = 0.97
  private inline val mostCoarser = 1000.0
  /** of the limits, to be free beside what was asked for */
  private inline val shareOfRefusal = 1.0 / 32
  private inline val shareWhenStuck = 0.9
  private inline val leastShare = 0.6
  private inline val mostLoads = 8
  /** what is read while they come may be nearer than the rest of them */
  private inline val mostStands = 1024
  /** what is finer than wanted by less stays so when memory is short, or things at a bound would come and go */
  private inline val stepsToSpare = 2

  private def part(size: GeometrySize, share: Double): GeometrySize =
    GeometrySize((size.vertices * share).toLong, (size.words * share).toLong, (size.versions * share).toLong)

  private def roomFor(limits: SceneLimits, share: Double): SceneSize = SceneSize(part(limits.geometry, share), (limits.imageBytes * share).toLong)

  private def atLeastZero(size: SceneSize): SceneSize = {
    val geometry = size.geometry
    SceneSize(GeometrySize(Math.max(0, geometry.vertices), Math.max(0, geometry.words), Math.max(0, geometry.versions)), Math.max(0, size.imageBytes))
  }

  /** what a scene has room for now */
  def leftOf(scene: Scene, limits: SceneLimits): SceneSize =
    SceneSize(part(limits.geometry, brimGeometry) - scene.geometry.taken, limits.imageBytes - scene.images.taken)
}
