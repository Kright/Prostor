package me.kright.prostor.scene.pipeline

/** @param switching for objects between two versions: it covers the samples of its version alone */
private[scene] final case class SwitchablePrograms(plain: WantedProgram, switching: WantedProgram)
