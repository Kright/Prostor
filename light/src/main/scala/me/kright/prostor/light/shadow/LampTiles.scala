package me.kright.prostor.light.shadow

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.light.given

import scala.collection.mutable.ArrayBuffer

/** Which lamp has which tiles of an atlas. One that has lived long has holes, so a tile that finds no place drives smaller ones out of the
 * place where they are the least, and they go elsewhere in the same frame. */
private[light] final class LampTiles(val atlas: ShadowAtlas) {
  private val cellsInRow = ShadowTile.pageSide / ShadowTile.leastSide
  private val cellsInPage = cellsInRow * cellsInRow
  /** by page and then by the curve of Morton */
  private val owners = new Array[MappedLamp | Null](atlas.pageLimit * cellsInPage)
  /** lamps that were driven out and are to be placed again */
  val displaced: ArrayBuffer[MappedLamp] = ArrayBuffer[MappedLamp]()
  /** those that have an old map yet */
  val fading: ArrayBuffer[MappedLamp] = ArrayBuffer[MappedLamp]()

  /** Gives `lamp` a map of the side that it is to have, or a smaller one if there is no room, and all of it is to be drawn. The old one is
   * seen for a moment yet if only the size has changed and both fit.
   *
   * @param most  the largest side
   * @param views there is room for so many faces in the frame, with those driven out
   * @return false if there is no room and all is as it was */
  def place(lamp: MappedLamp, most: Int, views: Int): Boolean = {
    if (lamp.fading > 0) endFading(lamp)
    val fades = lamp.isDrawn && !lamp.isAnew
    if (take(lamp, most, mayDrive = 0)) {
      swap(lamp)
      if (fades) {
        lamp.fading = LampTiles.framesToFade
        fading += lamp
      } else give(lamp.before)
      return true
    }

    val old = lamp.shown
    if (lamp.isDrawn && free + old.texels < lamp.texelsAt(most)) return false

    give(old)
    lamp.isDrawn = false
    var side = most
    while (side >= ShadowTile.leastSide) {
      if (take(lamp, side, mayDrive = views - lamp.faces)) {
        swap(lamp)
        return true
      }
      side /= 2
    }
    false
  }

  /** the largest of [[displaced]] leaves them */
  def nextDisplaced(): MappedLamp = {
    var largest = 0
    FastRange.cfor(1, _ < displaced.length, _ + 1)(i => if (displaced(i).shown.side > displaced(largest).shown.side) largest = i)
    val lamp = displaced(largest)
    displaced(largest) = displaced(displaced.length - 1)
    displaced.dropRightInPlace(1)
    lamp
  }

  def displacedFaces: Int = {
    var sum = 0
    for (i <- FastRange(displaced.length)) sum += displaced(i).faces
    sum
  }

  def release(lamp: MappedLamp): Unit = {
    if (lamp.fading > 0) endFading(lamp)
    give(lamp.shown)
    lamp.isDrawn = false
    lamp.isAnew = true
  }

  def endFading(lamp: MappedLamp): Unit = {
    lamp.fading = 0
    // `-=` makes an iterator
    var i = 0
    while (i < fading.length && (fading(i) ne lamp)) i += 1
    if (i < fading.length) fading.remove(i)
    give(lamp.before)
  }

  private def free: Long = atlas.tiles.texels - atlas.tiles.takenTexels

  private def swap(lamp: MappedLamp): Unit = {
    val old = lamp.shown
    lamp.shown = lamp.before
    lamp.before = old
    lamp.isAnew = true
  }

  /** for the map `before`, which has none
   *
   * @param mayDrive faces of other lamps */
  private def take(lamp: MappedLamp, side: Int, mayDrive: Int): Boolean = {
    val map = lamp.before
    map.side = side
    while (map.faces < lamp.faces) {
      if (!atlas.hasRoom(side) && !(mayDrive > 0 && driveOut(lamp, side, mayDrive - displacedFaces))) {
        give(map)
        return false
      }
      val tile = atlas.take(side)
      setOwner(tile, lamp)
      map.tiles(map.faces) = tile
      map.faces += 1
    }
    true
  }

  /** The lamps whose tiles are in the place with the fewest taken.
   *
   * @return false if there is no such place */
  private def driveOut(lamp: MappedLamp, side: Int, mayDrive: Int): Boolean = {
    val cells = LampTiles.cellsOf(side)
    var best = -1
    var least = Int.MaxValue
    FastRange.cfor(0, _ < owners.length, _ + cells) { first =>
      val taken = if (atlas.tiles.isShut(first / cellsInPage)) least else takenIn(first, cells, lamp, side, mayDrive, least)
      if (taken < least) {
        best = first
        least = taken
      }
    }
    if (best < 0) return false

    FastRange.cfor(best, _ < best + cells, _ + 1) { cell =>
      val owner = owners(cell)
      if (owner != null) {
        release(owner)
        displaced += owner
      }
    }
    true
  }

  /** cells, `least` or more if there are as many or if someone there must not leave */
  private def takenIn(first: Int, cells: Int, lamp: MappedLamp, side: Int, mayDrive: Int, least: Int): Int = {
    var taken = 0
    var faces = 0
    var last: MappedLamp | Null = null
    FastRange.cfor(first, _ < first + cells, _ + 1) { cell =>
      val owner = owners(cell)
      if (owner != null) {
        val isLarger = owner.shown.side >= side || owner.fading > 0 && owner.before.side >= side
        if ((owner eq lamp) || owner.isPlanned || isLarger) return least
        taken += 1
        if (owner ne last) faces += owner.faces
        last = owner
        if (taken >= least || faces > mayDrive) return least
      }
    }
    taken
  }

  private def give(map: LampMap): Unit = {
    for (face <- FastRange(map.faces)) {
      setOwner(map.tiles(face), null)
      atlas.give(map.tiles(face))
    }
    map.faces = 0
  }

  private def setOwner(tile: ShadowTile, lamp: MappedLamp | Null): Unit = {
    val first = tile.page * cellsInPage + tile.code
    FastRange.cfor(first, _ < first + LampTiles.cellsOf(tile.side), _ + 1)(cell => owners(cell) = lamp)
  }
}


private[light] object LampTiles {
  /** a map of another size takes the place of the old one in a quarter of a second */
  inline val framesToFade = 15

  private def cellsOf(side: Int): Int = (side / ShadowTile.leastSide) * (side / ShadowTile.leastSide)
}
