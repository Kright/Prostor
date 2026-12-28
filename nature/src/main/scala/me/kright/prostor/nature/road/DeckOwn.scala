package me.kright.prostor.nature.road

import me.kright.prostor.model.LinearColor
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture, Pad}

/** the parameters of the material of bridges
 *
 * @param kind      a [[DeckKind.code]]
 * @param halfWidth of the road, metres */
private[nature] final case class DeckOwn(asphalt: LinearColor, kind: Int, concrete: LinearColor, halfWidth: Float, wood: LinearColor, soilMap: GpuTexture,
                                         rockMap: GpuTexture, noise: GpuTexture, pad: Pad[8] = Pad()) derives GpuStruct
