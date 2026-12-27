package me.kright.prostor.light.shadow

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.light.PreciseBoxes
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The maps of the sun in [[PreciseBoxes]]; [[SunMaps]] asks for them. */
private[light] final class SunBoxes(boxes: PreciseBoxes) extends ShadowMapOwner {
  /** those of this list that have maps, the first is read before others */
  private val chosen = ArrayBuffer[SunBoxMap]()
  /** in the `ShadowDraws` of this list, -1 for a map that is good as it is */
  private val views = new Array[Int](boxes.settings.boxes)
  private val clips = ArraySeq.fill(boxes.settings.boxes)(Matrix4d(new Array[Double](16)))

  /** that this list reads */
  def count: Int = chosen.length

  /** texels, the first is read before others */
  def sides: ArraySeq[Int] = ArraySeq.tabulate(count)(i => chosen(i).tileSide)

  /** nothing was drawn as it was planned */
  def forget(): Unit = foreachMap(_.forget())

  /** no light casts */
  def drop(): Unit = {
    chosen.clear()
    foreachMap { map =>
      map.side = 0
      boxes.tiles.give(map)
    }
  }

  /** see [[SunMaps.plan]] */
  def plan(track: CasterTrack, light: Pga3dVector, draws: ShadowDraws): Unit = {
    if (boxes.lamps.isPlanned) throw new IllegalStateException("`LampMaps` has planned its maps of the boxes: `SunMaps.plan` comes before, for the sun is the first to have room")
    chosen.clear()
    foreachMap(_.side = 0)
    for (i <- FastRange(boxes.count)) {
      val box = boxes.ranked(i).nn
      box.sun.turn(box, light)
      box.sun.side = boxes.tiles.fit(box.sideOf(box.sun.tileSide, boxes.settings.side))
      if (box.sun.side > 0) chosen += box.sun
    }
    settle()

    for (i <- FastRange(count)) {
      val map = chosen(i)
      views(i) = if (track.everything || map.isStale || isTouched(map, track)) ask(map, clips(i), draws) else -1
    }
  }

  def draw(list: VulkanCommandList, scene: Scene, draws: ShadowDraws): Unit = for (i <- FastRange(count)) {
    if (views(i) >= 0) {
      val tile = chosen(i).tile
      draws.declareReads(list, scene)
      list.render(boxes.tiles.atlas.pageOf(tile).continued(list)) { render =>
        render.within(tile.x, tile.y, tile.side, tile.side)
        render.clearDepth(0f)
        draws.draw(render, scene, views(i))
      }
    }
  }

  /** @return [[count]] of them */
  def write(list: VulkanCommandList, seen: SceneSelection): GpuAddress[SunBoxRow] = {
    list.write(count)(i => chosen(i).row(seen.viewpoint.origin, boxes.tiles.atlas.pageOf(chosen(i).tile).image.whole.texture))
  }

  override def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit = boxes.all(tag).sun.tell(commands, isWhole)

  override def nameOf(tag: Int): String = s"precise box $tag, the sun"

  /** gives the maps their tiles */
  private def settle(): Unit = {
    val tiles = boxes.tiles
    foreachMap(map => if (map.tileSide != map.side) tiles.give(map))
    if (!tiles.takeAll(chosen)) {
      boxes.lamps.giveAll()
      if (!tiles.takeAll(chosen)) {
        // the holes are in the way; into empty pages all go, the largest first
        foreachMap(tiles.give(_))
        tiles.takeAll(chosen)
        tiles.dropWithout(chosen)
      }
    }
  }

  private def isTouched(map: SunBoxMap, track: CasterTrack): Boolean = {
    var i = 0
    while (i < track.moving.size) {
      if (isIn(map, track.moving(i).before) || isIn(map, track.moving(i).after)) return true
      i += 1
    }
    i = 0
    while (i < track.still.size) {
      if (isIn(map, track.still(i))) return true
      i += 1
    }
    false
  }

  private inline def isIn(map: SunBoxMap, ball: Pga3dSphere): Boolean = map.isReached(ball.center.x, ball.center.y, ball.center.z, ball.r)

  /** @return the number of its map there */
  private def ask(map: SunBoxMap, clip: ArrayView2dFlat[Double], draws: ShadowDraws): Int = {
    map.drawNow()
    map.writeClip(clip)
    boxes.ofDrawn += 1
    draws.add(clip, ViewKind.Shadow, owner = this, tag = map.number, map.expected)
  }

  private inline def foreachMap(inline body: SunBoxMap => Unit): Unit = for (i <- FastRange(boxes.all.length)) body(boxes.all(i).sun)
}
