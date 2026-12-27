package me.kright.prostor.scene.bones

import me.kright.prostor.scene.{PooledMesh, ScenePart}
import me.kright.prostor.scene.gpu.{ObjectBounds, UnsentChange}
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.GpuAddress

/** A mesh with bones in a [[GeometryPool]]: behind the vertices that are drawn it has them at rest. By the thread that changes the scene. */
private[scene] final class BentMesh(val pooled: PooledMesh, val bones: ModelBones) {
  val boxes: BoneBoxes = new BoneBoxes(pooled.mesh)
  /** all that are in the table of objects */
  val parts: java.util.ArrayList[ScenePart] = new java.util.ArrayList[ScenePart]()
  private val pose = new UnsentChange

  /** by the last [[bend]] */
  var isMoved = false
  /** the last [[give]] gave something: vertices to bend by [[rows]] */
  var isGiven = false
  var rows: GpuAddress[BoneRow] = GpuAddress[BoneRow](0)

  /** @param before the pose of the last call */
  def bend(before: Array[Float], rows: Array[Float]): Unit = {
    isMoved = !boxes.standAlike(before, rows)
    if (isMoved) {
      boxes.find(rows)
      showSphere()
      pose.mark()
    }
  }

  /** apart from the long search, beside which HotSpot has no room to take the objects away */
  private def showSphere(): Unit = pooled.sphere = boxes.sphere

  /** A pose waits while no kind of view may see the mesh. */
  def give(list: VulkanCommandList): Boolean = {
    isGiven = pose.isWaiting && isSeen
    if (isGiven) {
      rows = bones.rowsIn(list)
      pose.giveTo(list)
      pooled.vertexChanges += 1
    }
    isGiven
  }

  private def isSeen: Boolean = {
    var i = 0
    while (i < parts.size && ObjectBounds.seenIn.of(parts.get(i).chain) == 0) i += 1
    i < parts.size
  }
}


private[scene] object BentMesh {
  given CanEqual[BentMesh | Null, Null] = CanEqual.derived
}
