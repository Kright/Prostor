package me.kright.prostor.scene

/** What a material that is traced mirrors, in a scene that was given `reflections`. Each has shaders of its own, which take a driver seconds. */
enum SceneMirroring derives CanEqual {
  /** where a [[SceneSelection]] has no `reflections` */
  case Sky
  /** where it has them */
  case World
}
