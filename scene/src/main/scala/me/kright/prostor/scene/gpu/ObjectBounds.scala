package me.kright.prostor.scene.gpu

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.glsl.{GlslPiece, PackedBits}
import me.kright.prostor.scene.ViewKind
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3}

import scala.collection.immutable.ArraySeq

/** What LOD and culling read of every object, every frame.
 *
 * @param metres of the centre of the sphere, not of the pose; `inside` is the rest
 * @param radius of the vertices as they are in the mesh: culling adds the [[MaterialType.reach]] of the bucket
 * @param chain made by [[ObjectBounds.chain]]; 0 is the empty chain: such an object is never drawn */
final case class ObjectBounds(metres: IVec3, radius: Float, inside: Pga3dVector, chain: Int) derives GpuStruct, CanEqual


object ObjectBounds {
  /** the number of the first [[LodVersion]] */
  val firstVersion: PackedBits = PackedBits("the first version of an object", shift = 0, count = 19)
  val bucket: PackedBits = PackedBits("the bucket of an object", shift = 19, count = 8)
  /** [[ViewKind]]`.bit`s joined */
  val seenIn: PackedBits = PackedBits("the kinds of views that see an object", shift = 27, count = 5)

  /** of a slot where no object is */
  val none: ObjectBounds = ObjectBounds(IVec3(0, 0, 0), radius = 0, Pga3dVector.zero, chain = 0)

  def chain(firstVersion: Int, bucket: Int, seenIn: Int): Int = {
    this.firstVersion(firstVersion) | this.bucket(bucket) | this.seenIn(seenIn)
  }

  /** the chain of an object that shadows may see, for one of the two kinds of them */
  def shadowOf(chain: Int, isMoving: Boolean): Int = chain & ~seenIn((if (isMoving) ViewKind.StillShadow else ViewKind.MovingShadow).bit)

  val glsl: GlslPiece = new GlslPiece("object_bounds", ArraySeq(GpuStruct[ObjectBounds]),
    s"""// gives: int bucketOf(ObjectBounds bounds); int firstVersionOf(ObjectBounds bounds); int viewKindsOf(ObjectBounds bounds)
       |int firstVersionOf(ObjectBounds bounds) { return ${firstVersion.glsl("bounds.chain")}; }
       |int bucketOf(ObjectBounds bounds) { return ${bucket.glsl("bounds.chain")}; }
       |int viewKindsOf(ObjectBounds bounds) { return ${seenIn.glsl("bounds.chain")}; }
       |""".stripMargin)
}
