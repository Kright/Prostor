package me.kright.prostor.voices

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.sound.Directivity

/** Where one output of a voice is heard.
 *
 * @param at      in the axes of the body it rides on
 * @param levelDb the most it reaches a metre away, by which it is chosen: [[me.kright.prostor.sound.SoundSource.levelDb]]
 * @param ahead   the side of the body it is loud on, by its `directivity` */
final case class VoicePlace(output: Int, at: Pga3dPoint, levelDb: Double, directivity: Directivity = Directivity.none, ahead: Pga3dVector = Pga3dVector(0, 0, 1))
