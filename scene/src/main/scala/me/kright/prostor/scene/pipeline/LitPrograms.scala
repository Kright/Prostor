package me.kright.prostor.scene.pipeline

/** The light of a [[MaterialType]] by one kind of reflections.
 *
 * @param thin of [[MaterialCoverage.isThin]] */
private[scene] final case class LitPrograms(opaque: SwitchablePrograms, thin: SwitchablePrograms, blended: WantedProgram)
