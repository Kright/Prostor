package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.{Environment, Viewpoint}
import me.kright.prostor.scene.cull.{BlendedObjects, ChosenVersion, MeshletBucket, MeshletBuckets}
import me.kright.prostor.scene.gpu.{ListOwned, ObjectBounds, ObjectTable, SceneBuffers, SceneTables, ScratchBuffer}
import me.kright.prostor.scene.mirror.PlacedGlass
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress, Pad}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What a scene shows to one viewpoint: the version of every object, for all displays, shadows and mirrors. Made by [[Scene.select]], good
 * in its list alone. */
final class SceneSelection private[scene](tables: SceneTables)(using VulkanDevice) extends ListOwned {
  private var ofViewpoint: Viewpoint | Null = null
  private var objects = 0
  private var roomForObjects = 0
  private var buckets = 0
  /** by the number of a bucket, and one more: how many objects are in those before it */
  private val before = new Array[Int](ObjectBounds.bucket.largest + 2)
  /** as [[SceneBuckets.ofMarkings]] */
  private[scene] var markings = ArraySeq.empty[Int]
  /** of [[SceneTables.changesSent]] */
  private[scene] var changesSent = 0L

  val buffers: SceneBuffers = new SceneBuffers(tables)
  private[scene] val blended = new BlendedObjects
  /** the glasses of all mirrors that are not hidden, in the world */
  private[scene] val mirrors = ArrayBuffer[PlacedGlass]()
  /** some of its objects may go by pieces: [[meshlets]] says which */
  private[scene] var hasMeshlets = false
  /** nobody asks for it while nothing goes by pieces, nor is it made before */
  private[scene] lazy val meshlets = new MeshletBuckets
  /** [[ObjectTable.hasLods]] */
  private[scene] var hasLods = false
  val chosen: ScratchBuffer[ChosenVersion] = new ScratchBuffer("scene/chosen")

  /** the data of the `Environment` */
  var sky: GpuUntypedAddress = GpuUntypedAddress(0)
  var lights: GpuAddress[SceneLight] = GpuAddress(0)
  var lightCount: Int = 0

  /** For whoever makes what the [[SceneReflections]] of the scene read, between [[Scene.select]] and the first draw; 0, as it is after `select`: all mirror
   * the sky. */
  var reflections: GpuUntypedAddress = GpuUntypedAddress(0)

  private[scene] def isTraced: Boolean = reflections.bits != 0

  def viewpoint: Viewpoint = ofViewpoint.nn

  /** the slots, those of holes among them */
  def objectCount: Int = objects

  /** at least as many as [[objectCount]]: buffers of so many do not grow with each that comes */
  def objectRoom: Int = roomForObjects

  /** the largest number of a bucket */
  def bucketCount: Int = buckets

  def bucket(number: Int): DrawBucket = tables.objects.buckets(number)

  def reachOf(bucket: Int): Float = tables.objects.buckets.reachOf(bucket)

  def objectCountOf(bucket: Int): Int = before(bucket + 1) - before(bucket)

  /** in the buckets below `bucket` */
  def objectsBefore(bucket: Int): Int = before(bucket)

  def objectsInBuckets: Int = before(buckets + 1)

  private[scene] def begin(list: VulkanCommandList, from: Viewpoint, cullsMeshlets: Boolean): Unit = {
    val table = tables.objects
    ofViewpoint = from
    reflections = GpuUntypedAddress(0)
    buffers.complete(list)
    changesSent = tables.changesSent
    objects = table.slots.end
    roomForObjects = table.room
    buckets = table.buckets.size
    markings = table.buckets.ofMarkings
    hasLods = table.hasLods
    for (bucket <- FastRange(buckets + 1)) before(bucket + 1) = before(bucket) + table.buckets.objectCount(bucket)
    hasMeshlets = cullsMeshlets && {
      meshlets.share(table.buckets, tables.mostBatches)
      meshlets.room > 0
    }
    blended.gather(table)
    gatherMirrors(table)
    if (objectRoom > 0) chosen.reserve(objectRoom)
  }

  private def add(part: ScenePart, number: Int, glass: MirrorShape): Unit = {
    val shape = part.material.parameters.nn.value.match {
      case own: MirrorParameters => own.bent(glass)
      case _ => glass
    }
    mirrors += new PlacedGlass(shape, part, number)
  }

  private def gatherMirrors(table: ObjectTable): Unit = {
    mirrors.clear()
    for (k <- FastRange(table.mirrors.size)) {
      val part = table.mirrors.get(k)
      val (node, shape) = (part.node, part.mirror)
      if (shape != null && (ObjectBounds.seenIn.of(part.chain) & ViewKind.Display.bit) != 0) {
        val copies = node.copies
        val aimed = node.nearestAbove(_.mirrorAim != null)
        for (stand <- FastRange(node.standCount)) {
          val place = node.inWorld(stand)
          val aim = if (aimed == null) null else aimed.mirrorAim.nn.at(aimed.inWorld(stand).pose)
          if (copies == null) add(part, stand, shape.at(place, aim))
          else for (i <- FastRange(copies.size)) add(part, stand * copies.size + i, shape.at(place * copies(i), aim))
        }
      }
    }
  }

  private[scene] def light(list: VulkanCommandList, environment: Environment): Unit = {
    sky = environment.write(list, viewpoint)
    val shining = environment.lights
    lightCount = shining.size
    lights = list.write(lightCount)(i => SceneLight(shining(i).towards, Pad(), shining(i).illuminance, Pad()))
  }

  /** a [[MaterialCoverage]]`.ordinal` by the number of a bucket */
  private[scene] def writeCoverage(list: VulkanCommandList): GpuAddress[Int] =
    list.write(bucketCount + 1)(bucket => if (bucket == 0) 0 else this.bucket(bucket).coverage.ordinal)

  private[scene] def writeMeshletBuckets(list: VulkanCommandList): GpuAddress[MeshletBucket] = meshlets.write(list, tables.objects.buckets)

  /** in place of [[light]], for passes of depth alone: a push refuses 0 */
  private[scene] def leaveDark(): Unit = {
    sky = GpuUntypedAddress(buffers.materials.address.bits)
    lights = GpuAddress(buffers.materials.address.bits)
    lightCount = 0
  }

  override def close(): Unit = chosen.close()
}
