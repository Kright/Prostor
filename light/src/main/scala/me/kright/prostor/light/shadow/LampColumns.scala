package me.kright.prostor.light.shadow

import java.util.Arrays

/** What [[LampMaps]] goes through for every lamp in every frame, by its number: among thousands of objects that alone is slow. */
private[light] final class LampColumns {
  /** lamps that were ever there */
  var count = 0
  var metres = new Array[Double](64)
  /** 0 for no lamp */
  var faces = new Array[Int](64)
  /** of a face, texels, by the distance alone */
  var wanted = new Array[Int](64)
  /** within the budget; 0 for a lamp that is left without a map */
  var side = new Array[Int](64)
  /** what else its maps leave out, `Scene.groupOf`; -1 for nothing */
  var except: Array[Int] = Array.fill(64)(-1)
  /** of the side that a lamp of its kind has, 0 for a lamp that casts no shadow */
  var mapScale: Array[Double] = Array.fill(64)(1.0)

  def reserve(count: Int): Unit = {
    if (count > faces.length) {
      val before = faces.length
      val room = Math.max(count, 2 * before)
      metres = Arrays.copyOf(metres, room)
      faces = Arrays.copyOf(faces, room)
      wanted = Arrays.copyOf(wanted, room)
      side = Arrays.copyOf(side, room)
      except = Arrays.copyOf(except, room)
      Arrays.fill(except, before, room, -1)
      mapScale = Arrays.copyOf(mapScale, room)
      Arrays.fill(mapScale, before, room, 1.0)
    }
    this.count = Math.max(this.count, count)
  }
}
