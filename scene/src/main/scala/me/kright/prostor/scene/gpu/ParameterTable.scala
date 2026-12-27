package me.kright.prostor.scene.gpu

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.model.{Material, MaterialSlot}
import me.kright.prostor.scene.{MaterialParameters, MaterialType, SceneMemory, SceneParameters}
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanBuffer, VulkanDevice}

import java.util.NoSuchElementException

/** The parameters of all materials of one type of one's own. The threads are those of [[MaterialTable]].
 *
 * @param materials whose they are */
final class ParameterTable[P](private[scene] val materials: MaterialTable, val materialType: MaterialType[P], parameters: MaterialParameters[P], compiler: ShaderCompiler, startCount: Int)
                             (using VulkanDevice) extends AutoCloseable {
  private given GpuStruct[P] = parameters.struct
  private given GpuStruct[RecordChangesPush[P]] = parameters.changesPush

  private val scope = new CloseableScope
  private val label = s"scene/materials/${materialType.name}"
  val values: GrowingBuffer[VulkanBuffer[P]] = scope.addOrCloseScope(GrowingBuffer.of(label, startCount))
  val changes: RecordChanges[P] = scope.addOrCloseScope(new RecordChanges(values, compiler))
  val numbers: RangePool = new RangePool(label, limit = 1 << 20)

  /** @param textureOf a map of the slot by its name
   * @param taken     its number goes back with this */
  private[scene] def add(material: Material, slot: MaterialSlot, textureOf: String => GpuTexture, taken: CloseableScope): SceneParameters[P] = {
    val value = try parameters.of(slot, textureOf) catch {
      case e: NoSuchElementException =>
        throw new IllegalArgumentException(s"material '${material.name}': its slot lacks what the $materialType asks for: ${e.getMessage}", e)
    }
    val number = numbers.take(1, taken)
    values.reserve(number + 1)
    values.write(number, 1)(parameters.write(value, _))
    new SceneParameters(this, number, material.name, value)
  }

  private[scene] def change(entry: SceneParameters[P], to: P): Unit = {
    if (entry.isRemoved) throw new IllegalStateException(s"the parameters of the material '${entry.material}' are changed, and its model is closed")
    val place = changes.placeFor(entry.number)
    val bytes = parameters.struct.kind.size.toLong
    parameters.write(to, changes.recordMemory.asSlice(place * bytes, bytes))
    changes.keep(entry.number, place)
    entry.currentValue = to
    entry.isChanged = true
  }

  /** before its number goes back */
  private[scene] def remove(entry: SceneParameters[?]): Unit = {
    if (entry.isChanged) changes.forget(entry.number)
    entry.isRemoved = true
  }

  def memory: SceneMemory = values.memory(numbers.taken)

  override def close(): Unit = scope.close()
}
