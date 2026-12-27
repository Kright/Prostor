package me.kright.prostor.scene.gpu

import me.kright.prostor.scene.NodeLod
import me.kright.prostor.vulkan.struct.GpuStruct

/** What the [[NodeLod]]s of an object and those above it say. Read only in a scene that has any.
 *
 * @param second metres from which the second version of the mesh is shown, `third` the third and so on; infinite where there is none, all of them for the rule
 * @param comes  the first four are a [[LodRange]]
 * @param ball   the slot of the [[VersionsBall]] that the range is measured to, -1 for the ball of the object itself
 * @param number among the versions that are nodes, 0 for the finest */
final case class ObjectLod(comes: Float, begin: Float, goes: Float, end: Float, detail: Float, band: Float, second: Float, third: Float, fourth: Float, fifth: Float,
                           ball: Int, number: Int) derives GpuStruct, CanEqual


object ObjectLod {
  /** @param own the nearest one that is said */
  private[scene] def apply(own: NodeLod, range: LodRange, ball: Int, number: Int): ObjectLod = {
    ObjectLod(range.comes.toFloat, range.begin.toFloat, range.goes.toFloat, range.end.toFloat, own.detail.toFloat, own.band.toFloat,
      own.distanceOfMesh(0).toFloat, own.distanceOfMesh(1).toFloat, own.distanceOfMesh(2).toFloat, own.distanceOfMesh(3).toFloat, ball, number)
  }
}
