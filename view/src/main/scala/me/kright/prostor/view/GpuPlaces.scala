package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.vulkan.struct.IVec3

/** A place in doubles as two fields of a record: the whole metres and the rest. `nearOrigin` of GLSL joins them. */
object GpuPlaces {
  extension (metres: IVec3) def toPoint: Pga3dPoint = Pga3dPoint(metres.x, metres.y, metres.z)

  extension (place: Pga3dPoint) {
    /** downwards; exact within 2³¹ metres from zero, beyond them the nearest `Int` */
    def wholeMetres: IVec3 = IVec3(Math.floor(place.x).toInt, Math.floor(place.y).toInt, Math.floor(place.z).toInt)

    /** from 0 to 1; 1 itself is met, where the rest rounds up to it */
    def insideMetre: Pga3dVector = Pga3dVector(place.x - Math.floor(place.x), place.y - Math.floor(place.y), place.z - Math.floor(place.z))
  }
}
