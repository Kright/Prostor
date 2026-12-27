package me.kright.prostor.model

enum MaterialState derives CanEqual {
  case Opaque
  /** a texel is there when its alpha is at least `threshold` */
  case CutOut(threshold: Double)
  case Blended
  /** What lies on a surface: painted lines, tracks of tyres, dirt, decals. Blended as `Blended` is, over the surface and under all glass.
   *
   * @param layer of two that lie on each other the one of the larger number is above */
  case Marking(layer: Int = 0)
}
