package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dOBB}

/** What moves and stops sound, but throws none back. Who is in it, or sounds in it, is not shut in. */
final class MovingBox private[acoustics](val name: String, box: Pga3dAABB, val material: AcousticMaterial, walls: Walls) extends AutoCloseable {
  @volatile private[acoustics] var standing = new BoxPlace(Pga3dOBB(box))

  /** where it is */
  def place: Pga3dOBB = standing.box

  /** Each frame, from any thread.
   *
   * @param pose of what the box was measured in */
  def move(pose: Pga3dMotor): Unit = standing = new BoxPlace(pose.sandwich(Pga3dOBB(box)))

  def close(): Unit = walls.remove(this)
}
