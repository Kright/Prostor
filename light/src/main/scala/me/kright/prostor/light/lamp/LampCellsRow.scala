package me.kright.prostor.light.lamp

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

/** [[LampNumbers]] as shaders read them
 *
 * @param from     where the first cell begins, metres from the origin of the frame
 * @param perMetre how many cells
 * @param wide     blocks along x and z, `high` along y; 0 for no lamps */
private[light] final case class LampCellsRow(from: Pga3dVector, perMetre: Float, cells: GpuAddress[Int], wide: Int, high: Int) derives GpuStruct
