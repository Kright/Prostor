package me.kright.prostor.scenery

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.{AppLimits, AppQuality, AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.loading.*
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{CellRange, ModelException, WorldCell}
import me.kright.prostor.nature.Land
import me.kright.prostor.region.{Region, RegionCell, RegionGround, RegionSolid}
import me.kright.prostor.scene.{MaterialType, SceneLimits, SceneNode}
import me.kright.prostor.scenery.around.{LandAround, LandSurface, SeaSheet}
import me.kright.prostor.text.TextAlign
import me.kright.prostor.view.{ClearNoon, Environment, LineColor, Viewpoint}
import me.kright.prostor.vulkan.{VulkanDevice, VulkanPhysicalDevice}

import java.util.concurrent.{ConcurrentHashMap, ConcurrentLinkedQueue}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** A [[Region]] that is drawn, with the land around it to the horizon and all that lives in it. The app is that of [[Scenery.app]].
 *
 * It stands in `app.world`, beside what the program has there: the [[follow]] of either is for both. All is for the thread of the loop. Closed with the app, or before.
 *
 * @param layers what each cell is made of */
final class Scenery(app: ProstorApp, val region: Region, val layers: ArraySeq[SceneryLayer]) extends AutoCloseable {
  /** with the usual layers */
  def this(app: ProstorApp, region: Region) = this(app, region, SceneryLayer.usual(region))

  /** The hour of the sun, 0 to 24, by which people go to bed and their windows go out; how dark it is the sky of the app tells. The sky is of the program, or a [[ScenerySky]], which tells the hour here. */
  var hour = 12.0
  /** Whether the line that the makers of the map ask for is drawn in the corner. Who puts it to false shows `region.attribution` elsewhere. */
  var isAttributionDrawn = true

  private val world = app.world
  private var asked = Scenery.reachOn(app.device.physical)
  @volatile private var taker: (ModelException => Unit) | Null = null
  private val failures = new ConcurrentLinkedQueue[ModelException]()

  /** how many things each layer has told of a finer form that is on its way or there */
  private val countsOfLayers = new ConcurrentHashMap[ShownCell, ArraySeq[Int]]()
  /** squares of far forms where a layer has failed */
  private val broken = ConcurrentHashMap.newKeySet[WorldCell]().nn

  for (layer <- layers; needed <- layer.materials) require(app.types.exists(_.name == needed.name),
    s"the app does not know the material '${needed.name}' of ${layer.getClass.getSimpleName} and would draw it grey: make it with `types = Scenery.types ++ …`, those of layers of your own after the sign")

  /** of each of the [[layers]], null where nothing changes */
  val lives: ArraySeq[SceneryLife | Null] = {
    val begun = ArrayBuffer[SceneryLife | Null]()
    try for (layer <- layers) begun += layer.life(app, region) catch {
      case e: Throwable =>
        for (case life: SceneryLife <- begun) life.close()
        throw e
    }
    ArraySeq.from(begun)
  }
  /** who drives, sails and walks; null without a [[TrafficLayer]] */
  val traffic: TrafficLife | Null = lives.collectFirst { case life: TrafficLife => life }.orNull

  /** what lies beyond the region, known to who makes the first square */
  private lazy val around: LandAround = LandAround.of(region)
  private val key = s"city/${region.key}/land ${LandSurface.version}, ${layers.map(_.key).filter(_.nonEmpty).mkString(", ")}"
  /** The squares, each in its forms: of the region cells near the eye, and wider ones for all that is far, to the horizon. */
  val cells: CellWorld = new CellWorld(world, key, Scenery.squaresAround(region.cells), Scenery.formsOf(asked), isDivided, boxOf)(things)
  cells.mostSeconds = Scenery.secondsOfScene

  private val ofRegion = SceneryLand.of(region)
  private val lookingUp = app.work("the land around")(_ => (land = around, sea = SeaSheet.of(Scenery.widest(region.cells), least = Scenery.leastWide)(isOpenSea)))
  /** what the loop and those who ask the [[ground]] know of [[around]]; null until it is there */
  @volatile private var beyond: LandAround | Null = null
  private var sea: StreamedPart | Null = null

  /** the program or another scenery may follow the same world too */
  private val following = world.onFollow(() => tellLives())
  private var wasWhole = false
  private var isClosed = false
  app.scope(this)

  /** The ground, or the water where it is higher: in the region that of its cells, around it the land that is seen there. A bridge and a kerb are not in it. */
  val land: Land = Land { (x, z) =>
    val known = beyond
    if (known == null || region.cells.contains(x, z)) ofRegion.height(x, z) else known.seen(x, z)
  }

  /** Streets, bridges and walls for who walks or drives, as they are drawn, with what the [[layers]] have there that is solid; around the region the [[land]]. For any thread. In a run without a window that loads at once who asks waits. */
  val ground: RegionGround = new RegionGround(region, if (app.isAtOnce) null else app.executor, solidsOf, land.height)

  /** Once a frame, before the draw. In a run without a window that loads at once it returns when all is there.
   *
   * @throws ModelException for what cannot be made, unless [[onFailure]] takes it */
  def follow(viewpoint: Viewpoint): Unit = {
    followWorld(viewpoint)
    if (app.isAtOnce) while (!isSettled) {
      Thread.sleep(1)
      followWorld(viewpoint)
    }
    wasWhole ||= share == 1
    var i = 0
    while (i < lives.length) {
      val life = lives(i)
      if (life != null) life.follow(viewpoint, app.dt, hour)
      i += 1
    }
    if (isAttributionDrawn && region.attribution.nonEmpty) app.text.line(region.attribution, x = 0.992, y = 0.983, size = 0.0165, color = Scenery.colorOfMakers, align = TextAlign.Right)
  }

  /** How far cells are in their finer forms: as asked, or less while the memory is short. Another one between two frames costs what comes by it. */
  def reach: SceneryReach = asked.times(1 / cells.coarser)

  def reach_=(reach: SceneryReach): Unit = {
    asked = reach
    cells.forms = Scenery.formsOf(reach)
  }

  /** All was there once, to the horizon: for a loading screen. What comes later, as one flies on, comes coarse at first and leaves no hole. */
  def isReady: Boolean = wasWhole

  /** Nothing more is to come for where the eye is now. */
  def isSettled: Boolean = (beyond != null || lookingUp.failure != null) && cells.isSettled

  /** How much of all is there, 0 to 1. First come wide squares to the horizon, by a half of it, then what is finer around the eye. */
  def share: Double = {
    val ofAll = cells.shareOfAll
    // a card that is too small for all is not waited for
    if (ofAll < 1) ofAll / 2 else if (world.coarser > 1) 1 else 0.5 + 0.5 * cells.shareOfFiner
  }

  /** Metres to which it is there; infinite once all to the horizon is, coarse as it may be. For a haze that hides the rest: [[ScenerySky]]. */
  def madeTo: Double = if (isReady || app.isAtOnce || cells.shareOfAll == 1) Double.PositiveInfinity else 0

  /** Houses a hectare times their height around the middle, by which the sky is lit at night: 100 in an old town, 1000 among towers; 0 until it is known. */
  def homes: Double = {
    val known = beyond
    if (known == null) 0 else {
      val town = known.town(0, 0)
      town.perHectare * town.height
    }
  }

  /** `take` gets what cannot be made, in place of who calls [[follow]]: the cell is drawn without that layer then, or without that model. Before the first [[follow]]. */
  def onFailure(take: ModelException => Unit): this.type = {
    taker = take
    cells.onFailure((cell, form, why) => take(new ModelException(Scenery.nameOf(cell), form.toString, why.toString, why)))
    lookingUp.onFailure(why => take(new ModelException("the land around", place = "", why.toString, why)))
    this
  }

  /** The nodes of what a layer has told of a square, in its order; none where a model failed, for then nobody knows whose is which. Of a far form those of all layers, which are joined.
   *
   * @param layer its number in [[layers]] */
  def nodesOf(square: CellSquare, layer: Int): ArraySeq[SceneNode] = {
    val shown = Scenery.shownOf(square)
    val counts = countsOfLayers.get(shown)
    if (shown.detail == CellDetail.Far) square.nodes
    else if (counts == null || square.nodes.length != counts.sum) ArraySeq.empty
    else {
      val before = counts.take(layer).sum
      square.nodes.slice(before, before + counts(layer))
    }
  }

  override def close(): Unit = if (!isClosed) {
    isClosed = true
    app.scope.detach(this)
    following.close()
    lookingUp.close()
    for (case life: SceneryLife <- lives) life.close()
    cells.close()
    if (sea != null) sea.nn.close()
  }

  private def followWorld(viewpoint: Viewpoint): Unit = {
    takeLand()
    world.follow(viewpoint)
    while (!failures.isEmpty) {
      val why = failures.poll().nn
      val take = taker
      if (take == null) throw why else take(why)
    }
  }

  private def takeLand(): Unit = {
    val found = if (beyond == null) lookingUp.result else null
    if (found != null) {
      beyond = found.land
      val sheet = found.sea
      if (sheet != null) sea = world.add(sheet, Scenery.ruleOfSea).onFailure(failures.add(_))
    }
  }

  private def tellLives(): Unit = {
    val (left, arrived, parts) = (cells.left, cells.arrived, world.arrived)
    var i = 0
    while (i < left.length) {
      val shown = Scenery.shownOf(left(i))
      countsOfLayers.remove(shown)
      for (case life: SceneryLife <- lives) life.left(shown)
      i += 1
    }
    i = 0
    while (i < arrived.length) {
      val shown = Scenery.shownOf(arrived(i))
      for (case (life: SceneryLife, layer) <- lives.zipWithIndex) life.arrived(shown, nodesOf(arrived(i), layer))
      i += 1
    }
    for (part <- parts if part eq sea; case life: SceneryLife <- lives) life.arrived(Scenery.shownSea, part.nodes)
  }

  /** The sheet of the sea lies there. A cell of the region has its own water. */
  private def isOpenSea(square: WorldCell): Boolean = {
    if (!region.hasCells(square)) around.isOpenSea(square)
    else if (region.cells.covers(square)) region.isOpenSea(square)
    else square.side > RegionCell.side && square.cells(square.side / 2).forall(isOpenSea)
  }

  /** Beyond the region nothing is finer than it can be seen from there, but for who comes near. */
  private def isDivided(square: WorldCell): Boolean = {
    val own = region.cells
    val away = Math.max(Math.max(own.west - square.east, square.west - own.east), Math.max(own.north - square.south, square.north - own.south))
    if (square.side > RegionCell.side) !isOpenSea(square) && away < square.side / 2 else away < RegionCell.side
  }

  private def boxOf(square: WorldCell): Pga3dAABB = {
    val isCell = square.side == RegionCell.side && region.hasCells(square)
    val (steps, heights, land) = (if (isCell) 4 else 8, region.heights.coarser(square.side / 8), if (isCell) null else around)
    val corners = for (i <- 0 to steps; k <- 0 to steps; x = square.west + i * square.side / steps; z = square.north + k * square.side / steps) yield {
      if (land == null || region.cells.contains(x, z)) heights.land(x, z) else land.height(x, z)
    }
    val (low, high) = (corners.min, corners.max)
    // hills between the corners
    val spare = if (isCell) 0 else 0.3 * (high - low)
    Pga3dAABB(Pga3dPoint(square.west, low - 5 - spare, square.north), Pga3dPoint(square.east, high + 25 + spare, square.south))
  }

  private def things(cell: WorldCell, form: CellForm): ArraySeq[PartThing] = {
    val detail = Scenery.detailOf(form)
    if (cell.side > RegionCell.side && isOpenSea(cell)) ArraySeq.empty
    else if (detail == CellDetail.Far) {
      // It is kept on the disk, where a gap would stay. So the first error fails the square of cells, and gaps are left when that is made again, not to be kept.
      val square = WorldCell.at(cell.middleX, cell.middleZ, form.side * form.together)
      try ofLayers(cell, detail, hasGaps = broken.contains(square)).flatten catch {
        case e: Exception =>
          broken.add(square)
          throw e
      }
    } else {
      val told = ofLayers(cell, detail, hasGaps = taker != null)
      countsOfLayers.put(ShownCell(cell, detail), told.map(_.length))
      told.flatten
    }
  }

  /** what the ground of a layer that fails is without */
  private def solidsOf(cell: RegionCell): ArraySeq[RegionSolid] = layers.flatMap { layer =>
    try layer.solids(cell) catch {
      case e: Exception =>
        failures.add(new ModelException(Scenery.nameOf(cell.square), s"solids, ${layer.getClass.getSimpleName}", e.toString, e))
        ArraySeq.empty
    }
  }

  /** @param hasGaps without a layer that fails, which is told */
  private def ofLayers(cell: WorldCell, detail: CellDetail, hasGaps: Boolean): ArraySeq[ArraySeq[PartThing]] = {
    val ofLayer: SceneryLayer => ArraySeq[PartThing] = if (cell.side == RegionCell.side && region.hasCells(cell)) {
      val plan = region.cell(cell)
      _.things(plan, detail)
    } else {
      val square = new WideSquare(cell, region, around, isNear = detail != CellDetail.Far)
      layer => layer.wide(square).map {
        case made: PartModel if square.isNear => kept(made, s"${layer.key}/beside/${cell.ix} ${cell.iz}")
        case thing => thing
      }
    }
    layers.map { layer =>
      try ofLayer(layer).filter(_.places.size > 0) catch {
        case e: Exception if hasGaps =>
          failures.add(new ModelException(Scenery.nameOf(cell), s"$detail, ${layer.getClass.getSimpleName}", e.toString, e))
          ArraySeq.empty
      }
    }
  }

  /** in two forms of a square it is on the card once */
  private def kept(made: PartModel, name: String): PartFile = PartFile(ModelSource(s"$key/$name", version = 1)(_ => made.make), made.places)
}


object Scenery {
  given CanEqual[Scenery | Null, Null] = CanEqual.derived

  /** of the usual layers; `types = Scenery.types ++ …` for those of one's own */
  val types: ArraySeq[MaterialType[?]] = SceneryLayer.types

  /** An app for a scenery: with its materials, six tenths of the card, and to begin with what the card can do. Who wants more of a [[ProstorApp]] makes it with `types = Scenery.types, sceneLimits = Scenery.limits, startWith = Scenery.settings`. */
  def app(title: String, width: Int, height: Int, run: HeadlessRun | Null = null, environment: Environment = ClearNoon(), panels: Boolean = false, inspector: Boolean = false, types: ArraySeq[MaterialType[?]] = Scenery.types): ProstorApp =
    new ProstorApp(title, width, height, run, panels, inspector, environment, settings, types = types, sceneLimits = limits)

  /** What an app may take of the card, six tenths of it: a region has most of geometry, for houses have no pictures. */
  def limits(device: VulkanDevice): SceneLimits = limitsWithin(SceneLimits.ofCard(0.6)(device))

  /** @param usual whose bytes are parted anew between geometry, which is taken at once and whole, and pictures, which are taken as they come */
  def limitsWithin(usual: SceneLimits): SceneLimits = {
    val free = usual.geometryBytes + usual.imageBytes
    val geometry = Math.clamp(free * 11 / 20, Math.min(usual.geometryBytes, mostGeometry), mostGeometry)
    SceneLimits(geometryBytes = geometry, imageBytes = free - geometry, vertexShare = 0.6, objects = 1 << 19, materials = 1 << 15)
  }

  /** To start with: less on a card that is a part of the processor. There lamps have no shadows, one page of their maps took it 0.1 to 0.2 s in a frame. */
  def settings(limits: AppLimits): AppSettings = {
    val usual = AppSettings()
    if (limits.card.discrete) limits.nearest(usual) else {
      val light = AppQuality.Light.of(usual)
      limits.nearest(light.copy(scale = 0.85, light = light.light.copy(lamps = null)))
    }
  }

  private def reachOn(card: VulkanPhysicalDevice): SceneryReach = if (card.discrete) SceneryReach() else SceneryReach(near = 300, middle = 1200, far = 5000)

  /** bytes: a city of 35 km that is all houses takes 0.8 GB with what stands around the eye, open country a third of it */
  private inline val mostGeometry = 1_800_000_000L
  /** of the loop, for what comes into the scene */
  private inline val secondsOfScene = 0.0015
  private val ruleOfSea = new GrainByPixels(seenTo = Double.PositiveInfinity)
  /** to a life the sea is one far square */
  private val shownSea = ShownCell(WorldCell(0, 0, 1e6), CellDetail.Far)
  /** metres along a side of the squares that several cells are from afar: the narrowest is seen from the end of the far form on */
  private val sidesOfWide = ArraySeq(2000.0, 4000.0, 8000.0, 16_000.0, 32_000.0)
  val leastWide: Double = sidesOfWide.head
  /** metres beyond the region to which there is land at least */
  private inline val horizon = 60_000.0
  private val colorOfMakers = LineColor(1, 1, 1).withOpacity(0.85)

  private[scenery] def widest(cells: CellRange): CellRange = CellRange.around(cells.west - horizon, cells.north - horizon, cells.east + horizon, cells.south + horizon, sidesOfWide.last)

  /** in squares as wide as a cell */
  private def squaresAround(cells: CellRange): CellRange = {
    val (all, times) = (widest(cells), Math.round(sidesOfWide.last / RegionCell.side).toInt)
    CellRange(all.firstX * times, all.firstZ * times, (all.lastX + 1) * times - 1, (all.lastZ + 1) * times - 1, RegionCell.side)
  }

  /** far cells are made four by four: so few files, and each is still shown alone */
  private def formsOf(reach: SceneryReach): ArraySeq[CellForm] = {
    val ofCells = ArraySeq(
      CellForm(RegionCell.side, until = reach.near, name = CellDetail.Near.toString),
      CellForm(RegionCell.side, until = reach.middle, name = CellDetail.Middle.toString),
      CellForm(RegionCell.side, until = reach.far, together = 4, isCached = true, name = CellDetail.Far.toString))
    ofCells ++ sidesOfWide.zipWithIndex.map((side, i) => CellForm(side, until = if (side == sidesOfWide.last) Double.PositiveInfinity else Math.max(7 * side, reach.far * (1 << i) * 1.01), isCached = true))
  }

  private def detailOf(form: CellForm): CellDetail = if (form.name.isEmpty) CellDetail.Far else CellDetail.valueOf(form.name)

  private def shownOf(square: CellSquare): ShownCell = ShownCell(square.cell, detailOf(square.form))

  private def nameOf(cell: WorldCell): String = s"the cell ${cell.ix} ${cell.iz}"
}
