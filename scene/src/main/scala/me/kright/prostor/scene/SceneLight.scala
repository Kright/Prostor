package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Illuminance
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

/** A `DirectionalLight` of an `Environment` on the GPU. */
final case class SceneLight(towards: Pga3dVector, pad0: Pad[4], illuminance: Illuminance, pad1: Pad[4]) derives GpuStruct
