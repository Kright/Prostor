package me.kright.prostor.scenery.houses

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

/** @param light     of [[HouseLamps]], one for all houses
 * @param isShining 0 where there is none
 * @param frame     the ordinal of a [[HouseCodeFrame]] */
final case class HouseShown(light: GpuAddress[HouseLight], isShining: Int, frame: Int) derives GpuStruct
