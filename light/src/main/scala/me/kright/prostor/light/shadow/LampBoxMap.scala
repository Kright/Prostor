package me.kright.prostor.light.shadow

import me.kright.prostor.light.LampVolume

/** The map of a lamp for a [[PreciseBox]]: one face, towards the ball around the box.
 *
 * @param number among all of the boxes */
private[light] final class LampBoxMap(val number: Int) extends BoxMap {
  val map: LampMap = new LampMap
  private val sight = new BoxSight
  private var isForgotten = true
  /** of the lamp when the map was drawn */
  private var x, y, z, reach = 0.0
  /** the group that it leaves out */
  private var except = -1

  /** its number, -1 for none */
  var lamp = -1
  /** this list has chosen its lamp */
  var isChosen = false
  /** the row of the next box of the same lamp, -1 for none */
  var rowOfNext = -1
  /** of its box in [[LampList]] */
  var boxRow = 0

  override def tileSide: Int = map.side

  override def forget(): Unit = isForgotten = true

  override def take(tile: ShadowTile): Unit = {
    map.side = tile.side
    map.faces = 1
    map.tiles(0) = tile
    forget()
  }

  override def give(): ShadowTile = {
    map.side = 0
    map.tiles(0)
  }

  /** aims at the box and forgets what is not as it is now; what else has changed is not looked at */
  inline def follow(box: PreciseBox, volume: LampVolume, except: Int): Unit = {
    follow(box, volume.place.x, volume.place.y, volume.place.z, volume.reach, except)
  }

  def follow(box: PreciseBox, x: Double, y: Double, z: Double, reach: Double, except: Int): Unit = {
    val center = box.at(0).center
    val (toX, toY, toZ) = (x - center.x, y - center.y, z - center.z)
    val metres = Math.sqrt(toX * toX + toY * toY + toZ * toZ)
    sight.turn(box.at, toX / metres, toY / metres, toZ / metres)
    if (isForgotten || !sight.isPlaced || x != this.x || y != this.y || z != this.z || reach != this.reach || except != this.except) {
      this.x = x
      this.y = y
      this.z = z
      this.reach = reach
      this.except = except
      map.aim(sight.views, x, y, z, reach)
      map.forget()
      sight.drawNow()
      isForgotten = false
    }
  }
}
