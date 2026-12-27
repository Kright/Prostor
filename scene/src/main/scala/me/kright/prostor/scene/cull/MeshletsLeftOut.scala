package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.GpuStruct

/** Of a batch, for one list: pieces that are not drawn, and their triangles. */
private[scene] final case class MeshletsLeftOut(meshlets: Int, triangles: Int) derives GpuStruct, CanEqual


private[scene] object MeshletsLeftOut {
  val none: MeshletsLeftOut = MeshletsLeftOut(0, 0)
}
