package me.kright.prostor.acoustics

import me.kright.prostor.model.Placement

import java.lang.foreign.MemorySegment

/** A mesh that stands in an [[AcousticWorld]] until it is closed. */
final class StandingMesh private[acoustics](val mesh: AcousticMesh, val place: Placement, walls: Walls) extends AutoCloseable {
  /** of Steam Audio; null once it is gone */
  private[acoustics] var handle: MemorySegment | Null = null
  private[acoustics] val upright = new UprightWalls(mesh, place)
  @volatile private[acoustics] var isWanted = true
  private[acoustics] var isInScene = false

  /** From any thread, in any order with the world; a few milliseconds later nothing stops at it. */
  def close(): Unit = if (isWanted) {
    isWanted = false
    walls.changed(this)
  }
}
