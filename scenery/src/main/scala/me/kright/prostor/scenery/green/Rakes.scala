package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.model.Placement
import me.kright.prostor.region.traffic.{RakeTrails, Traffic, TrafficNet}
import me.kright.prostor.scenery.Livery

import scala.collection.immutable.ArraySeq

/** Trams or trains on their tracks: the wheels of all pieces go where those of the first have gone.
 *
 * @param shapes  of each of them
 * @param onMetre and `apart` as of a [[Traffic]]
 * @param seenTo  metres to where they are taken away, and `hiddenFrom` to where a new one may come
 * @param paints  of each of them, none for those that have their own */
final class Rakes(app: ProstorApp, net: TrafficNet, val shapes: ArraySeq[RakeShape], onMetre: Double, apart: Double, hiddenFrom: Double, seenTo: Double, seed: Long, paints: ArraySeq[Livery] = ArraySeq.empty) extends AutoCloseable {
  val count: Int = shapes.length

  /** the axle in front is that of the first piece */
  val traffic: Traffic = new Traffic(net, count, onMetre,
    front = shapes.map(shape => shape.pieces(0).length / 2 - shape.pieces(0).front).toArray,
    base = shapes.map(shape => shape.pieces(0).front - shape.pieces(0).back).toArray,
    length = shapes.map(_.length).toArray,
    seed, apart)
  traffic.hiddenFrom = hiddenFrom
  traffic.seenTo = seenTo
  /** of all pieces in a row, those of the first rake first */
  val herds: Herds = new Herds(app, shapes.flatMap(_.pieces.map(_.source)), shadowsTo = 120, oftenTo = 220)
  private val trails = new RakeTrails(traffic, longest = shapes.map(_.length).max)

  def follow(eye: Pga3dPoint, dt: Double): Unit = {
    traffic.follow(dt, eye.x, eye.z)
    trails.follow()
  }

  /** the axle of one that is `behind` metres after the first: x, y or z by `axis` */
  def trailOf(rake: Int, behind: Double, axis: Int): Double = trails.of(rake, behind, axis)

  def show(eye: Pga3dPoint): Unit = {
    herds.begin()
    var stand = 0
    var rake = 0
    while (rake < count) {
      val shape = shapes(rake)
      var piece = 0
      while (piece < shape.pieces.length) {
        if (traffic.way(rake) < 0) herds.hide(stand)
        else {
          val middle = shape.pieces(0).front + shape.middles(piece)
          if (herds.isDue(stand, eye, trailOf(rake, middle, 0), trailOf(rake, middle, 1), trailOf(rake, middle, 2))) herds.put(stand, eye, placeOf(rake, piece))
        }
        stand += 1
        piece += 1
      }
      rake += 1
    }
  }

  private def placeOf(rake: Int, number: Int): Placement = {
    val shape = shapes(rake)
    val piece = shape.pieces(number)
    // the first axle is so far before the middle of the first piece
    val front = shape.pieces(0).front + shape.middles(number) - piece.front
    val back = front + piece.front - piece.back
    val (x, y, z) = (trailOf(rake, front, 0), trailOf(rake, front, 1), trailOf(rake, front, 2))
    val (backX, backY, backZ) = (trailOf(rake, back, 0), trailOf(rake, back, 1), trailOf(rake, back, 2))
    val share = piece.front / (back - front)
    Placement.at(x + (backX - x) * share, y + (backY - y) * share + 0.02, z + (backZ - z) * share, yaw = Math.atan2(backX - x, z - backZ), scale = if (paints.isEmpty) 1 else paints(rake).scale, pitch = Math.atan2(y - backY, back - front))
  }

  override def close(): Unit = herds.close()
}
