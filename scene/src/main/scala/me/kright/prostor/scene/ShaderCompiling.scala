package me.kright.prostor.scene

/** When a [[Scene]] has the shaders of its materials made, which takes a driver that has never seen them seconds. Either way [[Scene.load]] returns when its model can be drawn. */
enum ShaderCompiling derives CanEqual {
  /** Those of the materials that models have. The first [[Scene.change]] of one into glass, a cut-out, a marking or a thin thing makes those of that, and the frame waits: [[Scene.shaderHalt]]. */
  case WhenNeeded
  /** all that the types of the models may ever ask for: no frame waits */
  case Beforehand
}
