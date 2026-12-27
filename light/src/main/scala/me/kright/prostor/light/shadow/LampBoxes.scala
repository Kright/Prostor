package me.kright.prostor.light.shadow

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.light.{FrameLamps, PreciseBoxes, given}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import java.util.BitSet
import scala.collection.mutable.ArrayBuffer

/** The maps of lamps in [[PreciseBoxes]]: of the brightest ones in each. [[LampMaps]] asks for them. */
private[light] final class LampBoxes(boxes: PreciseBoxes) extends ShadowMapOwner {
  private val most = boxes.settings.lamps
  private val views = new MapViews
  private val touched = new BitSet
  /** of a box, the brightest first */
  private val numbers = new Array[Int](most)
  private val brightness = new Array[Double](most)
  /** those of this list, by box and by light */
  private val chosen = ArrayBuffer[LampBoxMap]()

  /** in this list */
  var isPlanned = false

  /** that this list reads */
  def count: Int = chosen.length

  def apply(i: Int): LampBoxMap = chosen(i)

  /** nothing was drawn as it was planned */
  def forget(): Unit = foreachMap(_.forget())

  /** @param sunLux of the first light of the sky, whether it casts or not; 0 for none */
  def plan(lux: LampLux, lights: FrameLamps, track: CasterTrack, sunLux: Double, draws: ShadowDraws): Unit = {
    isPlanned = true
    views.begin(draws)
    chosen.clear()
    foreachMap(_.isChosen = false)
    for (i <- FastRange(boxes.count)) choose(boxes.ranked(i).nn, i, lux, lights, sunLux)
    foreachMap { map =>
      if (!map.isChosen) {
        map.lamp = -1
        map.side = 0
      }
    }
    settle()

    for (i <- FastRange(chosen.length)) {
      val map = chosen(i)
      if (track.everything) map.forget()
      val except = lux.lamps(map.lamp).except
      map.follow(boxes.ranked(map.boxRow).nn, lux.volumes(map.lamp), except)
      if (map.map.staleTexels < map.map.texels) touch(map, track)
      if (map.map.isStale) {
        views.add(map.map, owner = this, map.number, map.expected, except)
        boxes.ofDrawn += 1
      }
    }
  }

  def draw(list: VulkanCommandList, scene: Scene): Unit = views.draw(list, scene, boxes.tiles.atlas)

  /** tells each lamp the row of its map for the first box, and that the row of the next */
  def write(list: VulkanCommandList, lamps: ArrayBuffer[MappedLamp], origin: Pga3dPoint): GpuAddress[LampMapRow] = {
    FastRange.cfor(chosen.length - 1, _ >= 0, _ - 1) { i =>
      val lamp = lamps(chosen(i).lamp)
      chosen(i).rowOfNext = lamp.rowOfBox
      lamp.rowOfBox = i
    }
    list.write(chosen.length) { i =>
      val inBox = chosen(i)
      inBox.map.row(from = inBox.map.place - origin, textureOf = tile => boxes.tiles.atlas.pageOf(tile).image.whole.texture.index, before = inBox.rowOfNext, share = 0, state = 1, box = inBox.boxRow)
    }
  }

  def giveAll(): Unit = foreachMap(boxes.tiles.give(_))

  override def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit = {
    val number = MapViews.numberOf(tag)
    boxes.all(number / most).lamps(number % most).tell(commands, isWhole)
  }

  override def nameOf(tag: Int): String = {
    val number = MapViews.numberOf(tag)
    s"precise box ${number / most}, the map ${number % most} of lamps"
  }

  private def choose(box: PreciseBox, row: Int, lux: LampLux, lights: FrameLamps, sunLux: Double): Unit = {
    val found = findBrightest(box, lux, lights)
    val least = Math.max(sunLux, if (found == 0) 0 else brightness(0)) * LampBoxes.leastShare
    for (i <- FastRange(found)) if (brightness(i) >= least) {
      val held = mapOf(box, numbers(i))
      if (held != null) held.isChosen = true
    }
    for (i <- FastRange(found)) if (brightness(i) >= least) {
      val held = mapOf(box, numbers(i))
      val map = if (held != null) held else freeOf(box)
      map.lamp = numbers(i)
      map.isChosen = true
      map.boxRow = row
      map.side = boxes.tiles.fit(box.sideOf(map.map.side, boxes.settings.lampSide))
      if (map.side > 0) chosen += map
    }
  }

  /** @return how many of [[numbers]] */
  private def findBrightest(box: PreciseBox, lux: LampLux, lights: FrameLamps): Int = {
    val center = box.at(0).center
    val (x, y, z) = (center.x, center.y, center.z)
    touched.clear()
    lights.still.markLamps(x, y, z, box.radius, touched)
    lights.moving.markLamps(x, y, z, box.radius, touched)

    var found = 0
    var number = touched.nextSetBit(0)
    while (number >= 0) {
      val bright = lux.in(number, x, y, z, box.radius) * (if (mapOf(box, number) != null) 1.25 else 1)
      if (bright > 0) {
        var at = Math.min(found, most)
        while (at > 0 && brightness(at - 1) < bright) {
          if (at < most) {
            brightness(at) = brightness(at - 1)
            numbers(at) = numbers(at - 1)
          }
          at -= 1
        }
        if (at < most) {
          brightness(at) = bright
          numbers(at) = number
          found = Math.min(found + 1, most)
        }
      }
      number = touched.nextSetBit(number + 1)
    }
    found
  }

  private def mapOf(box: PreciseBox, lamp: Int): LampBoxMap | Null = {
    var i = 0
    while (i < most) {
      if (box.lamps(i).lamp == lamp) return box.lamps(i)
      i += 1
    }
    null
  }

  private def freeOf(box: PreciseBox): LampBoxMap = {
    var i = 0
    while (box.lamps(i).isChosen) i += 1
    box.lamps(i)
  }

  /** gives the maps their tiles */
  private def settle(): Unit = {
    val tiles = boxes.tiles
    foreachMap(map => if (map.tileSide != map.side) tiles.give(map))
    if (!tiles.takeAll(chosen)) {
      // the holes are in the way
      giveAll()
      tiles.takeAll(chosen)
      // those of the sun may be in the way still
      tiles.dropWithout(chosen)
    }
  }

  private def touch(map: LampBoxMap, track: CasterTrack): Unit = {
    for (i <- FastRange(track.still.size)) touch(map, track.still(i))
    for (i <- FastRange(track.moving.size)) {
      touch(map, track.moving(i).before)
      touch(map, track.moving(i).after)
    }
  }

  private inline def touch(map: LampBoxMap, ball: Pga3dSphere): Unit = map.map.touch(ball.center.x, ball.center.y, ball.center.z, ball.r)

  private inline def foreachMap(inline body: LampBoxMap => Unit): Unit = {
    for (i <- FastRange(boxes.all.length)) for (k <- FastRange(most)) body(boxes.all(i).lamps(k))
  }
}


private[light] object LampBoxes {
  /** of the light of the brightest one: nobody sees the shadows of a weaker one change */
  private inline val leastShare = 0.05
}
