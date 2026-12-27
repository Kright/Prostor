package me.kright.prostor.bench.world

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera

import scala.collection.immutable.ArraySeq

/** A way through a [[WorldMap]], by seconds.
 *
 * @param settles whether it is over when all near the eye is there, `seconds` at most */
final class WorldRun(val name: String, val shows: String, val seconds: Double, val settles: Boolean = false)(eye: (WorldMap, Double) => Pga3dPoint) {
  def place(map: WorldMap, at: Double): Pga3dPoint = eye(map, at)

  /** it looks where it goes, and ahead along the road where it stands */
  def pose(map: WorldMap, at: Double): Pga3dMotor = {
    val from = eye(map, at)
    val camera = new FlyingCamera(from)
    val high = from.y - map.height(from.x, from.z)
    camera.lookAt(Pga3dPoint(map.roadX(from.z + 60) - 2, from.y - Math.min(12, 0.06 * high), from.z + 60))
    camera.pose
  }

  /** in a second from then; nobody foresees a jump */
  def forecast(map: WorldMap, at: Double): Pga3dVector = {
    val way = eye(map, at + 0.05) - eye(map, at)
    if (way.norm > 100) Pga3dVector.zero else way * 20
  }
}


object WorldRun {
  private def onRoad(map: WorldMap, along: Double): Pga3dPoint = {
    val z = WorldMap.startZ + along
    val x = map.roadX(z) - 2
    Pga3dPoint(x, map.height(x, z) + 1.2, z)
  }

  val all: ArraySeq[WorldRun] = ArraySeq(
    new WorldRun("drive", "80 m/s along the road: fields, 3 km of the town, the wood", seconds = 60)((map, at) => onRoad(map, 2000 + 80 * at)),
    new WorldRun("flight", "250 m/s over all of it, 200 m high", seconds = 42)((map, at) => {
      val z = WorldMap.startZ + 500 + 250 * at
      Pga3dPoint(map.roadX(z), 200, z)
    }),
    new WorldRun("jump", "5 s on the road, then 10 km farther in one frame", seconds = 40, settles = true)((map, at) => onRoad(map, if (at < 5) 1000 else 11_000)))

  def named(name: String): WorldRun =
    all.find(_.name == name).getOrElse(throw new IllegalArgumentException(s"no run $name; there are ${all.map(_.name).mkString(", ")}"))
}
