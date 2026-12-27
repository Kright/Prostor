package me.kright.prostor.scene.gpu

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.model.Model
import me.kright.prostor.scene.{GeometryPool, LiveMesh, MaterialType, SceneLimits, SceneMemory, SceneModel, SceneSizes, given}
import me.kright.prostor.scene.bones.BonesPass
import me.kright.prostor.scene.caster.FrameCount
import me.kright.prostor.scene.cull.MeshletBatch
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice, VulkanListOrder}

import scala.collection.immutable.ArraySeq

/** All that a scene keeps on the GPU between frames.
 *
 * @param room    as of [[me.kright.prostor.scene.Scene]], and `leastMeshlets` too
 * @param types   beside [[MaterialType.standard]]
 * @param hasRays whether rays may meet what stands in the scene
 * @param hasMeshlets see [[me.kright.prostor.scene.Scene]] */
final class SceneTables(compiler: ShaderCompiler, room: SceneSizes | SceneLimits = SceneSizes(), types: ArraySeq[MaterialType[?]] = ArraySeq.empty,
                        hasRays: Boolean = false, hasMeshlets: Boolean = false, private[scene] val leastMeshlets: Int = SceneSizes.leastMeshlets)
                       (using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private[scene] val writer = new OneWriter
  private[scene] var isClosed = false
  /** null if all grows as is needed */
  val limits: SceneLimits | Null = SceneLimits.among(room)
  private val start = SceneLimits.sizesOf(room)
  val geometry: GeometryPool = scope.addOrCloseScope(new GeometryPool(compiler, room, hasMeshlets))
  /** that go by pieces for one set of views */
  private[scene] val mostBatches: Int = if (hasMeshlets) MeshletBatch.roomFor(start.meshlets) else 0
  val materials: MaterialTable = scope.addOrCloseScope(new MaterialTable(compiler, start, types, imageBytes = if (limits == null) Long.MaxValue else limits.imageBytes, hasRays = hasRays))
  val objects: ObjectTable = scope.addOrCloseScope(new ObjectTable(compiler, start, leastRoom = if (limits == null) 0 else limits.objects, hasMeshlets, leastMeshlets))
  private val bonesPass = scope.addOrCloseScope(new BonesPass(geometry, compiler))
  private val changes = objects.changes ++ materials.changes ++ geometry.recordChanges
  private val order = new VulkanListOrder
  private val frames = new FrameCount
  /** those that are not closed */
  private[scene] val live = new java.util.ArrayList[LiveMesh]()

  // written in this order and read in the reverse one, for a list is recorded beside the thread that changes the scene
  @volatile private var changedIn: VulkanCommandList | Null = null
  @volatile private var sentCount = 0L

  /** copies the geometry and the textures, on any thread */
  def load(model: Model): SceneModel = new SceneModel(model, this)

  /** Sends what has changed. Who reads a buffer in `list` after this asks its `complete(list)`, for a loader may make it longer at any
   * time. Lists are submitted in the order of these calls, and one that is given up takes with it those that came after it: a submit refuses
   * anything else.
   *
   * @param isFrame false for a question about the scene as it is: what moves and what rests is told by the next frame, as if nobody had asked */
  def update(list: VulkanCommandList, isFrame: Boolean = true): Unit = {
    order.next(list)
    if (isFrame) {
      if (objects.casters.isTracked) frames.next(list)
      objects.update(frames.current)
    } else objects.takeMoves()
    if (objects.isChanged) {
      changedIn = list
      sentCount += 1
    }
    geometry.complete(list)
    for (i <- FastRange(live.size)) live.get(i).send(list)
    bonesPass.record(list, objects.bent)
    RecordChanges.scatter(list, changes)
  }

  /** of the calls of [[update]] that have sent changes of objects */
  private[scene] def changesSent: Long = sentCount

  /** `list` has got changes of objects since there were so many [[changesSent]] */
  private[scene] def isChangedAfter(count: Long, list: VulkanCommandList): Boolean = sentCount != count && (changedIn eq list)

  def memory: ArraySeq[SceneMemory] = geometry.memory ++ materials.memory ++ objects.memory

  override def close(): Unit = {
    isClosed = true
    scope.close()
  }
}
