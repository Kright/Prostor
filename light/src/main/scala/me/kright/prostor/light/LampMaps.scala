package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.light.shadow.{LampLux, LampMap, LampMapRows, LampSizes, LampTiles, MappedLamp, MapViews, ShadowAtlas}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*

import java.util.{Arrays, BitSet}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The maps of the lamps of a [[FrameLamps]] around one viewpoint, kept from frame to frame; what has changed in the light of a lamp is drawn
 * anew. The scene must be `prepare`d for `ShadowImage.formats`. By the thread that changes the scene; closed before the scene.
 *
 * `boxes` are those of the `SunMaps` of this viewpoint, whose `plan` comes first then. Without `candela` the lamps in them are chosen by reach.
 *
 * In each list, after `select`: [[plan]], [[ShadowCuller.cull]], [[draw]], [[write]], and then `FrameLamps.write`. */
final class LampMaps(scene: Scene, placer: MapRowPlacer, startWith: LampShadows = LampShadows(), boxes: PreciseBoxes | Null = null,
                     candela: LampCandela | Null = null)(using VulkanDevice) extends ShadowMapOwner, VulkanListWatcher, AutoCloseable {
  private var itsSettings = startWith
  private var sampling = ShadowSampling.of(startWith.filter, startWith.bias)
  private val scope = new CloseableScope
  private val track = scope(scene.trackCasters())
  private val tiles = new LampTiles(scope(new ShadowAtlas("lamps/maps", startWith.pages)))
  private val views = new MapViews
  /** what did not fit in the last [[plan]] */
  val report: LampMapsReport = new LampMapsReport
  private val sizes = new LampSizes(startWith, report)

  /** by number, those that are gone too */
  private[light] val lamps = ArrayBuffer[MappedLamp]()
  /** of the first `count` */
  private[light] val rows = scope(new LampMapRows(lamps, tiles.atlas, boxes))
  private[light] var count = 0
  /** where they shine; reach 0 for no lamp */
  private val volumes = FlatBuffer[LampVolume]()
  private val lux = new LampLux(lamps, volumes, candela)
  /** the grid of lamps that stand by which `volumes` are, and what it had then */
  private var followed: LampGrid | Null = null
  private var followedVersion = 0L
  private val touched = new BitSet
  /** those that may wait to be drawn: all others have what they are to have */
  private val restless = new BitSet
  /** it has written, and is not submitted yet */
  private var ofList: VulkanCommandList | Null = null
  /** by the last [[plan]] */
  private val planned = ArrayBuffer[MappedLamp]()
  /** those with a list in `drawnBy` */
  private val underway = ArrayBuffer[MappedLamp]()
  /** lamps that wait: by urgency, the number is in the last bits */
  private var queue = new Array[Long](64)

  def settings: LampShadows = itsSettings

  /** Between two lists. The images stay, so only what they are read by may differ: `filter` and `bias`. */
  def settings_=(settings: LampShadows): Unit = {
    if (!settings.hasMapsOf(itsSettings)) throw new IllegalArgumentException(s"$settings take other maps than $itsSettings: make them anew")
    itsSettings = settings
    sampling = ShadowSampling.of(settings.filter, settings.bias)
  }

  /** why there is less memory than the budget has, null if there is as much */
  def refused: VulkanException | Null = tiles.atlas.refused

  /** of the images */
  def bytes: Long = tiles.atlas.bytes

  /** the number of the farthest lamp that was left without a map; there is one, by [[report]] */
  private[light] def farthestWithout: Int = lamps.indices.filter(i => lamps(i).side == 0 && lamps(i).wanted > 0).maxBy(lamps(_).metres)

  /** of the lamps that are lit and cast shadows
   *
   * @param nameOf a number */
  private[light] def frusta(nameOf: Int => String): ArraySeq[ShadowFrustum] = lamps.iterator.filter(_.wanted > 0).map { lamp =>
    val hasMap = lamp.isDrawn && lamp.side > 0
    val map = if (hasMap) lamp.shown else {
      val sought = new LampMap
      sought.faces = lamp.faces
      sought.aim(volumes(lamp.number))
      sought
    }
    ShadowFrustum(nameOf(lamp.number), map.place, if (hasMap) map.side else 0, map.corners)
  }.to(ArraySeq)

  /** that the last [[plan]] has asked for */
  def texelsDrawn: Long = views.texels

  /** @param group of things that cast no shadow in this lamp: `scene.groupOf` of a car for its headlamps; -1 for none. It stays until it is told anew. */
  def except(number: Int, group: Int): Unit = {
    reserve(number + 1)
    if (sizes.lamps.except(number) != group) {
      sizes.lamps.except(number) = group
      drawAnew(number)
    }
  }

  /** @param scale times the side that the map of a lamp of its kind has, see [[PlacedLamp.mapScale]]; 0 for a lamp that shines through all. It stays until it is told anew. */
  def mapScale(number: Int, scale: Double): Unit = {
    reserve(number + 1)
    sizes.lamps.mapScale(number) = scale
  }

  /** Finds what of the maps is to be drawn in `list`, and asks `draws` for it. */
  def plan(list: VulkanCommandList, seen: SceneSelection, lights: FrameLamps, draws: ShadowDraws): Unit = {
    list.watch(this)
    track.take(list)
    lights.update(seen.viewpoint.origin)
    views.begin(draws)
    count = Math.max(lights.still.end, lights.moving.end)
    reserve(count)
    tiles.atlas.retry()

    for (i <- FastRange(planned.length)) planned(i).isPlanned = false
    planned.clear()
    fade()
    follow(lights, seen.viewpoint.position)
    if (boxes != null) {
      boxes.begin(list, seen)
      boxes.lamps.plan(lux, lights, track, sunLux, draws)
    }
    tellChanges(lights)
    sizes.fit(tiles.atlas.tiles.texels) { number =>
      if (sizes.lamps.side(number) == 0) tiles.release(lamps(number))
      restless.set(number)
      rows.change(number)
    }
    askMostUrgent(list)
  }

  /** what [[plan]] has asked for, after the culling */
  def draw(list: VulkanCommandList): Unit = {
    views.draw(list, scene, tiles.atlas)
    if (boxes != null) boxes.lamps.draw(list, scene)
  }

  /** For [[FrameLamps.write]] of `list`. */
  def write(list: VulkanCommandList, seen: SceneSelection): Unit = if (count > 0) {
    rows.write(list, seen, count, sampling, placer)
    ofList = list
  }

  /** what is written is in the memory of one list */
  private[light] def requireWritten(list: VulkanCommandList): Unit = {
    if (count > 0 && (ofList ne list)) throw new IllegalStateException(s"the list \"${list.label}\" has no rows of the maps of lamps: `LampMaps.write` goes before `FrameLamps.write`")
  }

  /** The rows of `count` lamps, which nothing can go without; for the maker, before what takes all the memory there is and does with less. */
  private[light] def makeRoom(count: Int): Unit = rows.makeRoom(count)

  /** all maps are to be drawn anew */
  private[light] def forget(): Unit = for (i <- FastRange(lamps.length)) {
    lamps(i).shown.forget()
    restless.set(i)
  }

  override def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit = {
    val lamp = lamps(MapViews.numberOf(tag))
    lamp.commands = Math.max(lamp.commands, commands)
    if (!isWhole) {
      lamp.shown.forget(MapViews.faceOf(tag))
      restless.set(lamp.number)
    }
  }

  override def nameOf(tag: Int): String = s"lamp ${MapViews.numberOf(tag)}, face ${MapViews.faceOf(tag)}"

  override def submitted(list: VulkanCommandList): Unit = endOf(list, isGivenUp = false)

  override def givenUp(list: VulkanCommandList): Unit = endOf(list, isGivenUp = true)

  private def endOf(list: VulkanCommandList, isGivenUp: Boolean): Unit = {
    ofList = null
    FastRange.cfor(underway.length - 1, _ >= 0, _ - 1) { i =>
      val lamp = underway(i)
      if (lamp.drawnBy eq list) {
        lamp.drawnBy = null
        underway(i) = underway(underway.length - 1)
        underway.remove(underway.length - 1)
        if (isGivenUp) {
          lamp.isDrawn = false
          drawAnew(lamp.number)
        }
      }
    }
  }

  override def close(): Unit = scope.close()

  /** of the first light of the sky: by day no lamp is worth a map in a box */
  private def sunLux: Double = SunMaps.luxOf(scene.environment.lights)

  private def reserve(count: Int): Unit = {
    while (lamps.length < count) {
      lamps += new MappedLamp(lamps.length, sizes.lamps)
      volumes += LampVolume.none
    }
    sizes.lamps.reserve(count)
  }

  private def drawAnew(number: Int): Unit = {
    lamps(number).isAnew = true
    restless.set(number)
    rows.change(number)
  }

  private def fade(): Unit = FastRange.cfor(tiles.fading.length - 1, _ >= 0, _ - 1) { i =>
    val lamp = tiles.fading(i)
    lamp.fading -= 1
    if (lamp.fading == 0) tiles.endFading(lamp)
    rows.change(lamp.number)
  }

  private def follow(lights: FrameLamps, eye: Pga3dPoint): Unit = {
    val (still, moving) = (lights.still, lights.moving)
    val isOther = (still ne followed) || still.version != followedVersion
    followed = still
    followedVersion = still.version
    val movingEnd = moving.end
    sizes.begin()
    for (i <- FastRange(lamps.length)) {
      if (i < movingEnd && moving.has(i)) follow(i, moving, mayDiffer = true, eye)
      else if (still.has(i)) follow(i, still, mayDiffer = isOther, eye)
      else sizes.wantNothing(i)
    }
  }

  private inline def follow(i: Int, grid: LampGrid, inline mayDiffer: Boolean, eye: Pga3dPoint): Unit = {
    val volume = grid.volumes(i)
    if (mayDiffer && !volume.coversAs(volumes(i))) {
      volumes(i) = volume
      drawAnew(i)
    }
    if (sizes.lamps.mapScale(i) == 0) sizes.wantNothing(i) else sizes.want(i, metres = (volume.place - eye).norm, volume.cosine)
  }

  private def tellChanges(lights: FrameLamps): Unit = {
    if (track.everything) forget()
    for (i <- FastRange(track.still.size)) {
      val ball = track.still(i)
      touch(lights, ball.center.x, ball.center.y, ball.center.z, ball.r)
    }
    for (i <- FastRange(track.moving.size)) {
      val move = track.moving(i)
      touch(lights, move.before.center.x, move.before.center.y, move.before.center.z, move.before.r)
      touch(lights, move.after.center.x, move.after.center.y, move.after.center.z, move.after.r)
    }
  }

  private def touch(lights: FrameLamps, x: Double, y: Double, z: Double, radius: Double): Unit = {
    touched.clear()
    lights.still.markLamps(x, y, z, radius, touched)
    lights.moving.markLamps(x, y, z, radius, touched)
    var i = touched.nextSetBit(0)
    while (i >= 0) {
      lamps(i).shown.touch(x, y, z, radius)
      restless.set(i)
      i = touched.nextSetBit(i + 1)
    }
  }

  /** as many maps as the budget of a frame allows */
  private def askMostUrgent(list: VulkanCommandList): Unit = {
    if (queue.length < lamps.length) queue = new Array[Long](2 * lamps.length)
    var waiting = 0
    foreachRestless { i =>
      if (lamps(i).isWaiting) {
        queue(waiting) = lamps(i).urgency << LampMaps.numberBits | i
        waiting += 1
      }
    }
    Arrays.sort(queue, 0, waiting)
    FastRange.cfor(waiting - 1, _ >= 0, _ - 1) { i =>
      val lamp = lamps((queue(i) & (1 << LampMaps.numberBits) - 1).toInt)
      val fits = views.texels == 0 || views.texels + lamp.texelsToDraw <= settings.texelsAFrame
      // one that was driven out may be drawn already
      if (fits && !lamp.isPlanned) ask(lamp, list, most = lamp.side)
      while (tiles.displaced.nonEmpty) {
        val other = tiles.nextDisplaced()
        drawAnew(other.number)
        ask(other, list, most = Math.min(other.side, other.shown.side))
      }
    }

    report.waiting = 0
    report.latest = 0
    foreachRestless { i =>
      val lamp = lamps(i)
      if (lamp.isWaiting) {
        lamp.late += 1
        report.waiting += 1
        report.latest = Math.max(report.latest, lamp.late)
      }
      else {
        lamp.late = 0
        restless.clear(i)
      }
    }
  }

  private inline def foreachRestless(inline body: Int => Unit): Unit = {
    var i = restless.nextSetBit(0)
    while (i >= 0) {
      body(i)
      i = restless.nextSetBit(i + 1)
    }
  }

  private def ask(lamp: MappedLamp, list: VulkanCommandList, most: Int): Unit = {
    if (views.left < lamp.faces) return

    // one that finds no place may have lost what it had
    rows.change(lamp.number)
    if (!lamp.isInPlace) {
      if (!tiles.place(lamp, most, views.left)) return
    }
    else if (lamp.isAnew && lamp.fading > 0) tiles.endFading(lamp)

    if (lamp.isAnew) {
      lamp.shown.aim(volumes(lamp.number))
      lamp.shown.forget()
    }
    views.add(lamp.shown, owner = this, lamp.number, expected = if (lamp.commands < 0) ShadowDraws.unknownCommands else lamp.commands, lamp.except)
    lamp.isDrawn = true
    lamp.isAnew = false
    lamp.isPlanned = true
    planned += lamp
    if (lamp.drawnBy == null) underway += lamp
    lamp.drawnBy = list
  }
}


object LampMaps {
  private inline val numberBits = 20
}
