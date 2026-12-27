package me.kright.prostor.examples.islands

/** Whether the plane goes where the camera looks, or by the keys alone. */
enum Steering derives CanEqual {
  case ByMouse, ByKeys
}
