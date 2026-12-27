package me.kright.prostor.scene

enum NodeStanding derives CanEqual {
  case InScene, InAnotherScene
  /** or its model is closed */
  case Removed
}
