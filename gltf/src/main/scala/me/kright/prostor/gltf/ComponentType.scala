package me.kright.prostor.gltf

/** @param steps what a normalized integer is divided by, 1 where numbers are never normalized */
enum ComponentType(val code: Int, val size: Int, val steps: Double) derives CanEqual {
  case Byte extends ComponentType(5120, 1, 127)
  case UnsignedByte extends ComponentType(5121, 1, 255)
  case Short extends ComponentType(5122, 2, 32767)
  case UnsignedShort extends ComponentType(5123, 2, 65535)
  case UnsignedInt extends ComponentType(5125, 4, 1)
  case Float extends ComponentType(5126, 4, 1)

  def isIndex: Boolean = this == UnsignedByte || this == UnsignedShort || this == UnsignedInt
}

object ComponentType {
  def of(code: Int, place: GltfPlace): ComponentType =
    values.find(_.code == code).getOrElse(place.refuse(s"there is no component type $code"))
}
