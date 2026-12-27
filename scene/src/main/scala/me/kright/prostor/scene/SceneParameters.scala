package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.ParameterTable

/** The parameters that one material has of its [[MaterialType]]. Changed by [[Scene.change]].
 *
 * @param number   among those of the type
 * @param material whose they are */
final class SceneParameters[P] private[scene](private[scene] val table: ParameterTable[P], val number: Int, val material: String, firstValue: P) {
  private[scene] var currentValue = firstValue
  private[scene] var isChanged = false
  private[scene] var isRemoved = false

  /** as they are now */
  def value: P = currentValue
}
