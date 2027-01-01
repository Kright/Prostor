package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.model.Placement
import me.kright.prostor.region.site.Chance
import me.kright.prostor.region.traffic.{Traffic, TrafficNet}

/** People on pavements, paths and squares around the eye.
 *
 * @param count of those who go by themselves; one of three has somebody at the side */
final class Walkers(app: ProstorApp, net: TrafficNet, val count: Int = 500) extends AutoCloseable {
  /** the axle in front is where one is, that behind tells where one looks */
  val traffic: Traffic = new Traffic(net, count, onMetre = 0.035, front = Array.fill(count)(0.25), base = Array.fill(count)(0.45), length = Array.fill(count)(0.5), seed = 77)
  traffic.hiddenFrom = 110
  traffic.seenTo = 190
  for (i <- 0 until count) traffic.pace(i) = 0.8 + 0.45 * Chance.of(i, "pace")

  private val total = count + count / 3
  private val shapes: Array[WalkerShape] = Array.tabulate(total) { i =>
    val luck = Chance.of(i, "who")
    if (luck < 0.47) WalkerShape.Man else if (luck < 0.93 || i < count) WalkerShape.Woman else WalkerShape.Child
  }
  private val stands: Array[Int] = Array.tabulate(total)(i => (0 until i).count(shapes(_) == shapes(i)))
  private val clothes: Array[Int] = Array.tabulate(total)(i => (16 * Chance.of(i, "clothes")).toInt)
  /** metres to the right of the way of all who go there */
  private val aside: Array[Double] = Array.tabulate(total)(i => if (i < count) 0.7 * (Chance.of(i, "aside") - 0.5) else 0)
  private val walked: Array[Double] = Array.tabulate(total)(Chance.of(_, "stride"))
  val herds: Array[Herd] = WalkerShape.values.map(shape => new Herd(app, shape.source, shapes.count(_ == shape), shadowsTo = 40, oftenTo = 50, seenTo = 185))

  /** of the time between two frames, for their strides */
  def show(eye: Pga3dPoint, dt: Double): Unit = {
    var i = 0
    while (i < herds.length) {
      herds(i).begin()
      i += 1
    }
    i = 0
    while (i < total) {
      val leader = if (i < count) i else (i - count) * 3
      val herd = herds(shapes(i).ordinal)
      if (traffic.way(leader) < 0) herd.hide(stands(i))
      else {
        val speed = traffic.speed(leader)
        walked(i) += speed * dt / (0.8 * shapes(i).height)
        walked(i) -= Math.floor(walked(i))
        if (herd.isDue(stands(i), eye, traffic.x(leader), traffic.y(leader), traffic.z(leader))) herd.put(stands(i), eye, placeOf(i, leader))
      }
      i += 1
    }
  }

  private def placeOf(i: Int, leader: Int): Placement = {
    val right = if (i < count) aside(i) else aside(leader) + 0.62
    Placement.at(traffic.x(leader) - traffic.wayZ(leader) * right, traffic.y(leader), traffic.z(leader) + traffic.wayX(leader) * right, traffic.yaw(leader),
      scale = WalkerMaterial.scaleOf(if (traffic.speed(leader) < 0.15) -1 else walked(i), clothes(i)))
  }

  override def close(): Unit = herds.foreach(_.close())
}
