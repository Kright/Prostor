package me.kright.prostor.light.shadow

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.light.{MapRowPlacer, PreciseBoxes, ShadowSampling, given}
import me.kright.prostor.light.lamp.KeptRows
import me.kright.prostor.scene.SceneSelection
import me.kright.prostor.vulkan.struct.GpuAddress
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.mutable.ArrayBuffer

/** What the shaders read of [[LampMaps]]: two rows for each lamp, of its map and of the one whose place that takes, and those of precise boxes. */
private[light] final class LampMapRows(lamps: ArrayBuffer[MappedLamp], atlas: ShadowAtlas, boxes: PreciseBoxes | Null)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val kept: KeptRows[KeptMapRow] = scope(new KeptRows[KeptMapRow]("lamps/maps/rows"))
  private val placed = scope(new PlacedRows)
  /** those that the last list has found in precise boxes */
  private val inBoxes = ArrayBuffer[MappedLamp]()

  /** by the last [[write]] */
  var written: GpuAddress[LampMapRow] = GpuAddress(0)
  var samplings: GpuAddress[ShadowSampling] = GpuAddress(0)
  /** [[written]], as `boxMaps`, if no lamp has a map in a box: an address in a row is always of memory that is there */
  var boxRows: GpuAddress[BoxRow] = GpuAddress(0)
  var boxMaps: GpuAddress[LampMapRow] = GpuAddress(0)

  /** what they are made of is another for this lamp */
  def change(number: Int): Unit = {
    kept.change(2 * number)
    kept.change(2 * number + 1)
  }

  /** @param count of lamps, one at least */
  def write(list: VulkanCommandList, seen: SceneSelection, count: Int, sampling: ShadowSampling, placer: MapRowPlacer): Unit = {
    samplings = ShadowSampling.write(list, sampling, boxes)
    val hasBoxes = boxes != null && boxes.lamps.count > 0
    for (i <- FastRange(inBoxes.length)) inBoxes(i).rowOfBox = -1
    if (hasBoxes) {
      boxRows = boxes.nn.write(list, seen)
      boxMaps = boxes.nn.lamps.write(list, lamps, seen.viewpoint.origin)
    }
    for (i <- FastRange(inBoxes.length)) followBox(inBoxes(i))
    inBoxes.clear()
    if (hasBoxes) for (i <- FastRange(boxes.nn.lamps.count)) {
      val lamp = lamps(boxes.nn.lamps(i).lamp)
      followBox(lamp)
      if (lamp.rowOfBox == i) inBoxes += lamp
    }

    val all = kept.send(list, 2 * count)(i => rowOf(lamps(i / 2), isBefore = i % 2 == 1))
    written = placer.place(list, all, 2 * count, seen.viewpoint.origin, placed)
    if (!hasBoxes) {
      boxRows = GpuAddress(written.bits)
      boxMaps = written
    }
  }

  /** for so many lamps at least */
  def makeRoom(count: Int): Unit = {
    kept.reserve(2 * count)
    placed.makeRoom(2 * count)
  }

  override def close(): Unit = scope.close()

  /** the row of its map for the first box has come, gone or is another one */
  private def followBox(lamp: MappedLamp): Unit = if (lamp.rowOfBox != lamp.rowOfBoxBefore) {
    lamp.rowOfBoxBefore = lamp.rowOfBox
    change(lamp.number)
  }

  /** @param isBefore of the map whose place that of the lamp takes */
  private inline def rowOf(lamp: MappedLamp, isBefore: Boolean): KeptMapRow = {
    val map = if (isBefore) lamp.before else lamp.shown
    map.kept(
      textureOf = tile => textureOf(tile),
      before = if (!isBefore && lamp.fading > 0) 2 * lamp.number + 1 else -1,
      share = lamp.shareOfBefore,
      state = stateOf(lamp, map),
      boxes = if (isBefore) -1 else lamp.rowOfBox)
  }

  private def textureOf(tile: ShadowTile): Int = atlas.pageOf(tile).image.whole.texture.index

  private def stateOf(lamp: MappedLamp, map: LampMap): Int = if (lamp.side == 0) 0 else if (lamp.isDrawn) map.faces else LampMapRow.dark
}
