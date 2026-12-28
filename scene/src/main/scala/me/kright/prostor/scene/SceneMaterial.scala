package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.model.{MapRole, Material}
import me.kright.prostor.scene.gpu.{MaterialTable, ShownImages}
import me.kright.prostor.vulkan.{VulkanFeature, VulkanTicket}

/** A material of a [[SceneModel]]. Changed by [[Scene.change]].
 *
 * @param table        of the scene that has loaded it
 * @param number       of its [[MaterialRow]]
 * @param materialType what draws it
 * @param parameters   those of its type; null for the standard one
 * @param uploaded     its row, and before it all that was uploaded for it
 * @param taken        its number, to be given back
 * @param images       of its model
 * @param hasRays      whether rays may meet it */
final class SceneMaterial private[scene](private[scene] val table: MaterialTable, val number: Int, val materialType: MaterialType[?], val parameters: SceneParameters[?] | Null,
                                         val uploaded: VulkanTicket, private[scene] val taken: CloseableScope, private[scene] val images: ShownImages, hasRays: Boolean,
                                         firstValue: Material, firstTextures: CloseableScope) {
  private[scene] var currentValue = firstValue
  /** of the row it has now */
  private[scene] var textures = firstTextures
  private[scene] var isChanged = false
  private[scene] var isRemoved = false

  /** as it is now */
  def value: Material = currentValue

  /** what it is drawn as, or seen as by rays, in place of what it asks for, in words; null if all see it as it is */
  def note: String | Null = {
    val slot = value.slot
    if (MaterialVariant.of(value) == MaterialVariant.Tinted && !table.hasTints) {
      s"$this lets each channel through by the mean of its colour: the card has no `${VulkanFeature.DualSourceBlend.vulkanName}`"
    } else if (slot == null) null
    else if (slot.name != materialType.name) s"$this is for the type '${slot.name}', which the scene was not given: it is drawn as '${materialType.name}'"
    else if (hasRays && isGreyForRays) s"rays see $this without its colour, which only the maps of its slot have: `raytracing/README.md`, What to know"
    else null
  }

  /** who has given `baseColor` the mean of the maps has given it a hue; what is seen through a pane has a colour of its own */
  private def isGreyForRays: Boolean = {
    !MaterialVariant.hasHue(value.baseColor) && value.baseColorMap == null && value.transmission == 0 && value.slot.nn.maps.valuesIterator.exists(_.role == MapRole.Color)
  }

  override def toString: String = s"material '${value.name}'"
}
