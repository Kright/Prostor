package me.kright.prostor.engine

import me.kright.prostor.scene.ShaderHalt

/** Tells of each time that the loop stood because shaders were made: nothing else would say what it waited for. */
private[engine] final class ShaderWatch(title: String, tell: String => Unit) {
  private var told: ShaderHalt | Null = null

  /** for every frame, by the `shaderHalt` of its scene */
  def update(last: ShaderHalt | Null): Unit = {
    if (last != null && (last ne told)) {
      told = last
      if (last.seconds >= ShaderWatch.least) {
        tell(f"$title: the loop waited ${last.seconds}%.2f s for ${last.count} programs of shaders, needed for the first time by ${last.cause}. " +
          "`scene.prepare` makes them earlier, `compiling = ShaderCompiling.Beforehand` all that may be needed, with the models")
      }
    }
  }
}


private object ShaderWatch {
  /** seconds; what the driver has in its cache is there sooner */
  private inline val least = 0.03
}
