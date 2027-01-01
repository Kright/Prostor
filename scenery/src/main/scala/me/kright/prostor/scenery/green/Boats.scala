package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.model.Placement
import me.kright.prostor.region.traffic.{BoatKind, BoatWater, Sailing}

import scala.collection.immutable.ArraySeq

/** The boats of a [[Sailing]] in the scene of an app. */
final class Boats(app: ProstorApp, water: BoatWater, kinds: ArraySeq[BoatKind]) extends AutoCloseable {
  val sailing: Sailing = new Sailing(water, kinds)
  private val count = kinds.length
  val herds: Herds = new Herds(app, kinds.map(new BoatShape(_).source), shadowsTo = 150, oftenTo = 260)

  def show(eye: Pga3dPoint): Unit = {
    herds.begin()
    var i = 0
    while (i < count) {
      if (!sailing.isThere(i)) herds.hide(i)
      else {
        val (x, y, z) = (sailing.x(i), sailing.height(i), sailing.z(i))
        if (herds.isDue(i, eye, x, y, z)) herds.put(i, eye, Placement.at(x, y, z, yaw = -sailing.yaw(i)))
      }
      i += 1
    }
  }

  override def close(): Unit = herds.close()
}
