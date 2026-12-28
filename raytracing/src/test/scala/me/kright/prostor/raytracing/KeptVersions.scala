package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuArray

import scala.collection.mutable

/** The versions of all objects as a map of shadows has them that draws what it is told of and keeps the rest.
 *
 * @param inFlight frames that the loop does not wait for yet, so the scene hears of each so much later */
final class KeptVersions(followed: FollowedScene, inFlight: Int)(using device: VulkanDevice) extends AutoCloseable {
  private val scene = followed.scene
  private val track = scene.trackCasters()
  private val versions = mutable.HashMap[Int, Int]()
  private val frames = mutable.Queue[(readback: VulkanReadback, objects: Int, told: Seq[Pga3dSphere], isAnew: Boolean)]()
  /** things, in the frame that was looked at last */
  var toldCount = 0

  /** Draws a frame, and looks at the one that was drawn `inFlight` frames before.
   *
   * @return the slots of what was drawn in another version than is kept */
  def frame(viewpoint: Viewpoint): Seq[Int] = {
    device.queue.run("test/told") { list =>
      val seen = scene.select(list, viewpoint)
      followed.rays.follow(list, seen)
      track.take(list)
      val readback = new VulkanReadback("test/chosen", seen.objectCount * 4L)
      list.read(seen.chosen.buffer.slice(0, seen.objectCount), readback)
      val told = (0 until track.still.size).map(track.still(_)) ++ (0 until track.moving.size).map(track.moving(_).after)
      frames += ((readback = readback, objects = seen.objectCount, told = told, isAnew = track.everything))
    }
    if (frames.size > inFlight) look() else Seq.empty
  }

  def settle(viewpoint: Viewpoint): Unit = {
    var quiet = 0
    while (quiet < 6 + inFlight) {
      frame(viewpoint)
      quiet = if (followed.rays.pending == 0) quiet + 1 else 0
    }
  }

  override def close(): Unit = {
    while (frames.nonEmpty) look()
    track.close()
  }

  private def look(): Seq[Int] = {
    val (readback, objects, told, isAnew) = frames.dequeue()
    val chosen = GpuArray[ChosenVersion](readback.await())
    val drawn = Seq.tabulate(objects)(chosen(_).shownWith(1).version)
    readback.close()
    toldCount = told.size
    val slots = followed.slots(objects)
    for (slot <- slots if isAnew || told.contains(scene.tables.objects.sphere(slot))) versions(slot) = drawn(slot)
    slots.filter(slot => versions.get(slot) != Some(drawn(slot)))
  }
}
