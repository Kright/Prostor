package me.kright.prostor.scene.pipeline

/** The light of a [[MaterialType]] by one kind of reflections.
 *
 * @param thin   of [[MaterialVariant.Thin]]
 * @param tinted of [[MaterialVariant.Tinted]]; `blended` where there are no others */
private[scene] final case class LitPrograms(opaque: SwitchablePrograms, thin: SwitchablePrograms, blended: WantedProgram, tinted: WantedProgram)
