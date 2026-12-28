package me.kright.prostor.light

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.view.DirectionalLight
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.light.shadow.{SunAxes, SunBoxRow}
import me.kright.prostor.light.sun.{BlockRectangles, BlockSet, OuterBall, SunLevel, SunLevelRow, SunMap, SunRow}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuAddress

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The maps of the brightest directional light around one viewpoint, kept from frame to frame: what stands is drawn once, what moves when it
 * moves. The scene must be `prepare`d for `ShadowImage.formats`. By the thread that changes the scene; closed before the scene.
 *
 * In each list, after `select`: [[plan]], [[ShadowCuller.cull]], [[draw]], [[write]].
 *
 * @param boxes of this viewpoint alone, where shadows are finer; null for none */
final class SunMaps(scene: Scene, startWith: SunShadows = SunShadows(), boxes: PreciseBoxes | Null = null)(using VulkanDevice) extends ShadowMapOwner, VulkanListWatcher, AutoCloseable {
  private var itsSettings = startWith
  private var sampling = ShadowSampling.of(startWith.filter, startWith.bias)
  private val scope = new CloseableScope
  private val track = scope(scene.trackCasters())
  private val maps = scope.closeOnFailure(ArraySeq.tabulate(startWith.levels + 1)(i => scope(new SunMap(i, startWith.side))))
  private[light] val levels: ArraySeq[SunLevel] = scope.closeOnFailure(ArraySeq.tabulate(startWith.levels) { i =>
    scope(new SunLevel(i, startWith.texelOf(i), showsMoves = i < SunMaps.levelsWithMoves, maps(i)))
  })
  /** drawn by pieces, to take the place of the map of a level */
  private var spare = maps(startWith.levels)
  /** null if nothing is drawn into it */
  private var renewed: SunLevel | Null = null
  private var pieces = 0

  /** the light, a unit vector */
  private var towards = Pga3dVector(0, 1, 0)
  /** radians, since the list before; 0 after a jump */
  private var turned = 0.0
  /** metres from what casts to its shadow, at most */
  private var longestWay = SunMaps.leastWay
  /** its number, -1 for none */
  private var itsLight = -1
  private[light] var written: GpuAddress[SunRow] = GpuAddress(0)
  /** it has [[written]], and is not submitted yet */
  private var ofList: VulkanCommandList | Null = null
  /** what the maps have is not known */
  private var isLost = true

  private var itsAxes = new SunAxes(Pga3dVector(0, 1, 0))
  private var draws: ShadowDraws | Null = null
  /** of the views asked for, used again in the next list */
  private val clips = ArrayBuffer[ArrayView2dFlat[Double]]()
  private var viewCount = 0
  private val outerBefore, outerAfter = new OuterBall
  /** in `draws`, by the number of a map, and after those by the number of a level: of what moves */
  private val firstViews = new Array[Int](maps.length + levels.length)
  /** commands, by the tag of a view */
  private val expected = Array.fill(2 * firstViews.length)(ShadowDraws.unknownCommands)

  def settings: SunShadows = itsSettings

  /** Between two lists. The images stay, so only what they are read by may differ: `band`, `filter`, `bias` and `leastLux`. */
  def settings_=(settings: SunShadows): Unit = {
    if (!settings.hasMapsOf(itsSettings)) throw new IllegalArgumentException(s"$settings take other maps than $itsSettings: make them anew")
    itsSettings = settings
    sampling = ShadowSampling.of(settings.filter, settings.bias)
  }

  /** Finds what of the maps is to be drawn in `list`, and asks `draws` for it. */
  def plan(list: VulkanCommandList, seen: SceneSelection, draws: ShadowDraws): Unit = {
    list.watch(this)
    track.take(list)
    if (boxes != null) boxes.begin(list, seen)
    this.draws = draws
    viewCount = 0
    for (i <- FastRange(maps.length)) maps(i).rectangles.clear()
    if (turn(scene.environment.lights) || track.everything) isLost = true
    if (light < 0) {
      if (boxes != null) boxes.sun.drop()
      return
    }

    if (turned > 0) {
      track.heights.look()
      longestWay = Math.max(track.heights.span / Math.max(towards.y, SunMaps.leastSine), SunMaps.leastWay)
    }
    val eye = seen.viewpoint.position
    if (isLost) renewed = null
    for (i <- FastRange(levels.length)) follow(levels(i), eye)
    followWithSpare(eye)
    isLost = false
    tellChanges()
    renew(eye)
    for (i <- FastRange(levels.length)) {
      levels(i).fresh.removeAll(levels(i).map.stale)
      levels(i).map.takeStale()
    }
    planMoving()
    for (i <- FastRange(maps.length)) if (maps(i).rectangles.size > 0) ask(i, maps(i), maps(i).rectangles, maps(i).kind)
    for (i <- FastRange(levels.length)) {
      if (levels(i).showsMoves) ask(maps.length + i, levels(i).map, levels(i).rectangles, ViewKind.MovingShadow)
    }
    if (boxes != null) boxes.sun.plan(track, towards, draws)
  }

  /** what [[plan]] has asked for, after the culling */
  def draw(list: VulkanCommandList): Unit = {
    if (light < 0) return

    for (i <- FastRange(maps.length)) drawInto(list, maps(i).image, maps(i).rectangles, firstViews(i), clears = true)
    for (i <- FastRange(levels.length)) {
      val level = levels(i)
      val shown = level.shown
      if (shown != null && level.rectangles.size > 0) {
        list.copy(level.map.image.image.whole, shown.image.whole, level.copies)
        drawInto(list, shown, level.rectangles, firstViews(maps.length + i), clears = false)
      }
    }
    if (boxes != null) boxes.sun.draw(list, scene, draws.nn)
  }

  /** For [[FrameLamps.write]] of `list`. */
  def write(list: VulkanCommandList, seen: SceneSelection): Unit = if (light >= 0) {
    val origin = seen.viewpoint.origin
    val eye = seen.viewpoint.position
    val rows = list.write(levels.length)(i => rowOf(levels(i), origin, eye))
    val boxCount = if (boxes == null) 0 else boxes.sun.count
    val boxRows = if (boxCount == 0) GpuAddress[SunBoxRow](rows.bits) else boxes.nn.sun.write(list, seen)
    written = list.write(SunRow(towards, levels.length, ShadowSampling.write(list, sampling, boxes), rows, boxRows, settings.side.toFloat, boxCount,
      perBand = (1 / Math.max(settings.band, 1e-6)).toFloat))
    ofList = list
  }

  /** what is [[written]] is in the memory of one list */
  private[light] def requireWritten(list: VulkanCommandList): Unit = {
    if (light >= 0 && (ofList ne list)) throw new IllegalStateException(s"the list \"${list.label}\" has no rows of the maps of the sun: `SunMaps.write` goes before `FrameLamps.write`")
  }

  /** The number of the directional light that casts, since the last [[plan]]; -1 for none. */
  def light: Int = itsLight

  /** The largest angle, radians, between the light and what a map was drawn for. */
  def lag: Double = {
    var most = 0.0
    for (i <- FastRange(levels.length)) if (levels(i).map.isPlaced) most = Math.max(most, SunAxes.angle(levels(i).map.axes.towards, towards))
    most
  }

  /** none while no light casts */
  private[light] def frusta(eye: Pga3dPoint): ArraySeq[ShadowFrustum] = if (light < 0) ArraySeq.empty else levels.filter(_.map.isPlaced).map(_.frustum(eye, settings.filter))

  /** of its images */
  def bytes: Long = {
    var sum = 0L
    for (i <- FastRange(maps.length)) sum += maps(i).image.image.allocatedBytes
    for (i <- FastRange(levels.length)) {
      val shown = levels(i).shown
      if (shown != null) sum += shown.image.allocatedBytes
    }
    sum
  }

  override def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit = {
    expected(tag) = Math.max(expected(tag), commands)
    if (!isWhole) {
      val number = tag % firstViews.length
      if (number < maps.length) maps(number).forget() else levels(number - maps.length).fresh.clear()
    }
  }

  override def nameOf(tag: Int): String = {
    val number = tag % firstViews.length
    val level = if (number < maps.length) levels.indexWhere(_.map eq maps(number)) else number - maps.length
    if (level < 0) "the sun, a level that is drawn anew" else s"the sun, level $level"
  }

  override def submitted(list: VulkanCommandList): Unit = ofList = null

  override def givenUp(list: VulkanCommandList): Unit = {
    ofList = null
    isLost = true
  }

  override def close(): Unit = scope.close()

  /** to the first light, the brightest by [[me.kright.prostor.view.Environment.lights]], or to none if that is too weak
   *
   * @return whether it has jumped or is another one, so the maps are of no use */
  private def turn(lights: ArraySeq[DirectionalLight]): Boolean = {
    val lux = SunMaps.luxOf(lights)
    val casting = if (lux > 0 && lux >= settings.leastLux) 0 else -1
    val hasJumped = casting != itsLight || (casting >= 0 && SunAxes.angle(towards, lights(casting).towards) > SunMaps.jump)
    itsLight = casting
    turned = 0
    if (light >= 0) {
      if (!hasJumped) turned = SunAxes.angle(towards, lights(light).towards)
      towards = lights(light).towards
    }
    hasJumped
  }

  /** of maps placed now; the same while the sun stands, for they are placed anew on the way too */
  private def axes: SunAxes = {
    if (SunAxes.angle(itsAxes.towards, towards) > 0) itsAxes = new SunAxes(towards)
    itsAxes
  }

  private def follow(level: SunLevel, eye: Pga3dPoint): Unit = {
    val map = level.map
    if (isLost || !map.isPlaced || map.offMiddle(eye) > SunMaps.mostOffMiddle) {
      map.place(axes, level.texel, level.kind, eye, before = if (isLost || !map.isPlaced) null else map)
      level.fresh.clear()
      if (renewed eq level) renewed = null
    }
    else map.follow(eye)
  }

  /** as a level does, for it is read around the eye of the frame of its last piece, not of its first */
  private def followWithSpare(eye: Pga3dPoint): Unit = if (renewed != null) {
    if (spare.offMiddle(eye) > SunMaps.mostOffMiddle) renewed = null else spare.follow(eye)
  }

  private def tellChanges(): Unit = {
    val level = renewed
    for (i <- FastRange(track.still.size)) {
      val ball = track.still(i)
      for (k <- FastRange(levels.length)) levels(k).map.touch(ball)
      if (level != null) spare.touch(ball)
    }
    outerBefore.clear()
    outerAfter.clear()
    var way = 0.0
    for (i <- FastRange(track.moving.size)) {
      way = Math.max(way, wayOf(i))
      tellMoving(track.moving(i).before, outerBefore)
      tellMoving(track.moving(i).after, outerAfter)
    }
    if (way > 0) for (i <- FastRange(maps.length)) maps(i).moveBy(way)
  }

  /** metres of one of `track.moving`; if it turns in its place, a part of its size */
  private def wayOf(i: Int): Double = {
    val move = track.moving(i)
    Math.max(move.before.center.distanceTo(move.after.center), move.after.r / 16)
  }

  private inline def tellMoving(ball: Pga3dSphere, outer: OuterBall): Unit = tellMoving(ball.center.x, ball.center.y, ball.center.z, ball.r, outer)

  private def tellMoving(x: Double, y: Double, z: Double, r: Double, outer: OuterBall): Unit = if (outer.isNew(x, y, z, r)) {
    for (i <- FastRange(levels.length)) levels(i).move(x, y, z, r)
    if (renewed != null && !renewed.nn.showsMoves) spare.move(x, y, z, r)
  }

  /** Draws pieces of the maps that are to take the place of old ones, a map after the other. One whose last piece is drawn in this list is read in it. */
  private def renew(eye: Pga3dPoint): Unit = {
    for (i <- FastRange(levels.length)) levels(i).framesOld = if (isOld(levels(i), eye)) levels(i).framesOld + 1 else 0
    var left = piecesNow
    while (left > 0) {
      if (renewed == null) beginOldest(eye)
      val level = renewed
      if (level == null) return

      val more = Math.min(left, SunMaps.piecesOfMap - pieces)
      left -= more
      pieces += more
      if (pieces < SunMaps.piecesOfMap) spare.takeStale(rowsEnd = pieces * spare.blocks / SunMaps.piecesOfMap)
      else {
        // its last piece is drawn as what is stale in the map of a level
        val old = level.map
        level.replaceMap(spare)
        spare = old
        renewed = null
      }
    }
  }

  /** As many as the levels need, each a map by the time the light has turned by its step; a whole map at most: then it goes round among them. */
  private def piecesNow: Int = {
    var maps = 0.0
    for (i <- FastRange(levels.length)) maps += turned / levels(i).step(longestWay)
    Math.max(1, Math.ceil(Math.min(maps, 1) * SunMaps.piecesOfMap).toInt)
  }

  /** The level that has waited the longest, so one with short steps does not keep the others from theirs. */
  private def beginOldest(eye: Pga3dPoint): Unit = {
    var oldest = 0
    FastRange.cfor(1, _ < levels.length, _ + 1)(i => if (levels(i).framesOld > levels(oldest).framesOld) oldest = i)
    val level = levels(oldest)
    if (level.framesOld > 0) {
      renewed = level
      spare.place(axes, level.texel, level.kind, eye, before = level.map)
      pieces = 0
    }
  }

  private def isOld(level: SunLevel, eye: Pga3dPoint): Boolean = {
    SunAxes.angle(level.map.axes.towards, towards) > level.step(longestWay) || level.map.offMiddle(eye) > 1.0 / SunMap.depthInWidths
  }

  private def planMoving(): Unit = {
    for (i <- FastRange(levels.length)) levels(i).beginMoving()
    outerAfter.clear()
    var slot = track.nextMoving(0)
    while (slot >= 0) {
      val ball = track.balls(slot)
      if (outerAfter.isNew(ball)) for (i <- FastRange(levels.length)) if (levels(i).showsMoves) levels(i).addMoving(ball, settings.filter.reach)
      slot = track.nextMoving(slot + 1)
    }
    for (i <- FastRange(levels.length)) if (levels(i).showsMoves) levels(i).planMoving()
  }

  private def ask(number: Int, map: SunMap, rectangles: BlockRectangles, kind: ViewKind): Unit = {
    for (i <- FastRange(rectangles.size)) {
      if (viewCount == clips.length) clips += Matrix4d(new Array[Double](16))
      val clip = clips(viewCount)
      viewCount += 1
      map.writeClip(rectangles, i, clip)
      val isLarge = 4 * rectangles.width(i) * rectangles.height(i) >= map.blocks * map.blocks
      val tag = if (isLarge) number + firstViews.length else number
      val view = draws.nn.add(clip, kind, owner = this, tag, expected(tag))
      if (i == 0) firstViews(number) = view
    }
  }

  private def drawInto(list: VulkanCommandList, image: ShadowImage, rectangles: BlockRectangles, firstView: Int, clears: Boolean): Unit = {
    if (rectangles.size == 0) return

    val draws = this.draws.nn
    draws.declareReads(list, scene)
    list.render(image.continued(list)) { render =>
      if (clears) {
        for (i <- FastRange(rectangles.size)) {
          within(render, rectangles, i)
          render.clearDepth(0f)
        }
      }
      for (i <- FastRange(rectangles.size)) {
        within(render, rectangles, i)
        draws.draw(render, scene, firstView + i)
      }
    }
  }

  private def within(render: VulkanRenderCommands, rectangles: BlockRectangles, i: Int): Unit = render.within(
    x = rectangles.x(i) * BlockSet.texels,
    y = rectangles.y(i) * BlockSet.texels,
    width = rectangles.width(i) * BlockSet.texels,
    height = rectangles.height(i) * BlockSet.texels)

  /** `inline`: HotSpot leaves a method as long as this one alone, and then each row is an object */
  private inline def rowOf(level: SunLevel, origin: Pga3dPoint, eye: Pga3dPoint): SunLevelRow = {
    val map = level.map
    val axes = map.axes
    val scale = 1 / map.texel
    val deep = 1 / map.range
    val seamX = map.seamX * BlockSet.texels
    val seamY = map.seamY * BlockSet.texels
    val shown = level.shown
    val still = map.image.image.whole.texture
    SunLevelRow(
      column = Pga3dPlane(axes.right.x * scale, axes.right.y * scale, axes.right.z * scale, map.columnOf(origin)),
      row = Pga3dPlane(axes.down.x * scale, axes.down.y * scale, axes.down.z * scale, map.rowOf(origin)),
      depth = Pga3dPlane(axes.towards.x * deep, axes.towards.y * deep, axes.towards.z * deep, map.depthOf(origin)),
      shownX = (seamX + level.movingLeft * BlockSet.texels + settings.filter.reach).toFloat,
      shownY = (seamY + level.movingTop * BlockSet.texels + settings.filter.reach).toFloat,
      shownEndX = (seamX + level.movingRight * BlockSet.texels - settings.filter.reach).toFloat,
      shownEndY = (seamY + level.movingBottom * BlockSet.texels - settings.filter.reach).toFloat,
      eyeX = map.columnOf(eye).toFloat,
      eyeY = map.rowOf(eye).toFloat,
      eyeDepth = map.depthOf(eye).toFloat,
      reach = level.reach(settings.filter.reach).toFloat,
      reachDeep = level.reachDeep(eye).toFloat,
      still = still,
      shown = if (shown != null && level.movingRight > 0) shown.image.whole.texture else still)
  }
}


object SunMaps {
  /** the finest ones; farther away what moves is drawn as if it stood */
  private inline val levelsWithMoves = 4
  /** a map that is drawn anew takes so many frames, or fewer if the sun is quick */
  private inline val piecesOfMap = 8
  /** metres to what casts: steps of the light are not longer than for a thing as near */
  private inline val leastWay = 30.0
  /** of the height of the sun: when it sets shadows have no end */
  private inline val leastSine = 0.01
  /** radians in a frame: more is no turn of the sun but another hour of the program, and all is drawn at once */
  private inline val jump = 0.05
  /** [[SunMap.offMiddle]] of an eye that has not walked there but was put: its map is drawn at once */
  private inline val mostOffMiddle = 0.3

  /** of the light that casts shadows, if it is bright enough: the first one */
  private[light] def luxOf(lights: ArraySeq[DirectionalLight]): Double = if (lights.isEmpty) 0 else lights(0).illuminance.luminance
}
