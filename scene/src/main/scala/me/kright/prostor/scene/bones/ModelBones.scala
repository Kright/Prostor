package me.kright.prostor.scene.bones

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.PooledMesh
import me.kright.prostor.vulkan.VulkanCommandList
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.JAVA_FLOAT
import scala.collection.immutable.ArraySeq

/** The pose of a loaded model: where its bones are, for all its meshes that have some. By the thread that changes the scene.
 *
 * @param of      whose they are, for messages
 * @param pooled  with bones, each of this model alone */
private[scene] final class ModelBones(of: String, pooled: ArraySeq[PooledMesh]) {
  val meshes: ArraySeq[BentMesh] = pooled.map(new BentMesh(_, this))
  /** a pose has as many at least */
  val count: Int = meshes.map(_.boxes.boneCount).max

  /** the numbers of a [[BoneRow]] each, of the pose */
  private var rows = new Array[Float](count * ModelBones.rowSize)
  /** of the pose that is asked for */
  private var asked = new Array[Float](rows.length)
  for (i <- FastRange(count)) for (k <- FastRange(3)) rows(i * ModelBones.rowSize + 5 * k) = 1

  /** 0 outside of a [[BonesPass.record]] */
  private var sent = GpuAddress[BoneRow](0)

  for (mesh <- meshes) {
    mesh.pooled.bent = mesh
    mesh.pooled.isLive = true
  }

  /** Bends the meshes a bone of whose stands elsewhere than in the last pose, see [[BentMesh.isMoved]]; what is refused leaves that pose. */
  def bend(bones: FlatArray[Placement]): Unit = {
    if (bones.size < count) throw new IllegalArgumentException(s"$of has $count bones and is given places of ${bones.size}")
    var isFinite = true
    for (i <- FastRange(count)) isFinite &= ask(i, bones)
    if (!isFinite) refuse(bones)

    val before = rows
    rows = asked
    asked = before
    for (i <- FastRange(meshes.length)) meshes(i).bend(before, rows)
  }

  /** where `list` finds the rows, for as many meshes as ask until [[forgetList]] */
  def rowsIn(list: VulkanCommandList): GpuAddress[BoneRow] = {
    if (sent.bits == 0) {
      sent = GpuAddress(list.takeTransient(GpuStruct[BoneRow], count))
      MemorySegment.copy(rows, 0, list.transients.segment, JAVA_FLOAT, list.transients.offset, rows.length)
    }
    sent
  }

  def forgetList(): Unit = sent = GpuAddress(0)

  /** @return whether all its numbers are some */
  private def ask(i: Int, bones: FlatArray[Placement]): Boolean = {
    val place = bones(i)
    val pose = place.pose
    val scale = place.scale
    val origin = pose.origin
    val x = pose.axisX
    val y = pose.axisY
    val z = pose.axisZ
    askRow(i, 0, x.x * scale, y.x * scale, z.x * scale, origin.x) &
      askRow(i, 1, x.y * scale, y.y * scale, z.y * scale, origin.y) &
      askRow(i, 2, x.z * scale, y.z * scale, z.z * scale, origin.z)
  }

  private def askRow(i: Int, row: Int, m0: Double, m1: Double, m2: Double, m3: Double): Boolean = {
    val first = i * ModelBones.rowSize + 4 * row
    // + 0 makes 0 of -0, which `Arrays.equals` takes for another number
    asked(first) = m0.toFloat + 0f
    asked(first + 1) = m1.toFloat + 0f
    asked(first + 2) = m2.toFloat + 0f
    asked(first + 3) = m3.toFloat + 0f
    Math.abs(m0) + Math.abs(m1) + Math.abs(m2) + Math.abs(m3) < Float.MaxValue
  }

  private def refuse(bones: FlatArray[Placement]): Nothing = {
    val i = (0 until count).find(i => !ask(i, bones)).get
    throw new IllegalArgumentException(s"$of: the bone $i is to stand at ${bones(i).pose.origin}, of a scale ${bones(i).scale}: a place is finite")
  }
}


private[scene] object ModelBones {
  given CanEqual[ModelBones | Null, Null] = CanEqual.derived

  /** floats of a [[BoneRow]]: three rows of four */
  inline val rowSize = 12
}
