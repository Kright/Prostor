package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuStruct
import org.lwjgl.util.spvc.Spv.*

import scala.collection.immutable.ArraySeq

/** Holds one compiled stage to the rules of the wrapper: textures from the table, all else by address, no write through a `GpuAddress`.
 * The constructor throws for a stage that breaks them.
 *
 * @param program the label, for errors */
private[vulkan] final class VulkanReflection(program: String, spirv: VulkanSpirv) {
  private val stage = s"$program: ${spirv.name}"
  private val module = new SpirvModule(spirv)

  if (!module.entryPoints.exists(entry => entry.model == spirv.stage.executionModel && entry.name == "main")) {
    refuse(s"it is given as ${spirv.stage}, and there is no `main` of that stage in it")
  }

  module.variables.filter(variable => VulkanReflection.descriptors.contains(variable.storageClass)).foreach(requireOfTable)

  module.writtenReadOnly.headOption.foreach { block =>
    refuse(s"writes through $block, which is readonly: what a shader writes is a GpuOutput")
  }

  /** the structure in the block of push constants; null for a stage without them */
  private val pushed: SpirvType | Null = {
    module.variables.find(_.storageClass == SpvStorageClassPushConstant).map(_.kind) match {
      case None => null
      case Some(SpirvType.Struct(_, Seq(member: SpirvMember))) if member.kind.isInstanceOf[SpirvType.Struct] => member.kind
      case Some(_) => refuse("the block of push constants holds one structure: `layout(push_constant) uniform Push { LampPush push; };`")
    }
  }

  val takesPush: Boolean = pushed != null

  if (pushed != null && module.bytesOf(pushed) > VulkanTable.pushBytes) {
    refuse(s"${module.bytesOf(pushed)} bytes of push constants, ${VulkanTable.pushBytes} at most: put the rest behind a GpuAddress")
  }

  /** Throws unless a fragment stage writes each colour of a pass whole, and no other. Vulkan leaves anything in what is not written: the last
   * picture on one card, black on another; the validation layer says nothing. */
  def requireColors(formats: ArraySeq[VulkanFormat], blend: VulkanBlend): Unit = {
    for (output <- outputs if output.location >= formats.length) {
      refuse(s"writes a colour at the location ${output.location}, and the pass has ${if (formats.isEmpty) "none" else s"${formats.length}: ${formats.mkString(", ")}"}")
    }
    if (blend.hasTwoOutputs && formats.length != 1) refuse(s"$blend takes two outputs of the shader for one colour, and the pass has ${formats.length}")
    if (!blend.hasTwoOutputs && outputs.exists(_.index == 1)) refuse(s"writes an output of `index = 1`, which is for VulkanBlend.PremultipliedByChannel, and the pipeline has $blend")

    for ((format, i) <- formats.zipWithIndex) {
      val channels = if (blend.readsAlpha) 4 else format.channels
      requireWritten(s"the colour $i of the pass is $format${if (blend.readsAlpha) ", blended by alpha" else ""}", channels, location = i, index = 0)
      if (blend.hasTwoOutputs) requireWritten(s"the colour $i of the pass is blended by channel", channels = 4, location = i, index = 1)
    }
  }

  private def requireWritten(why: String, channels: Int, location: Int, index: Int): Unit = {
    // two variables may share a location by `component`
    val written = outputs.filter(output => output.location == location && output.index == index).map(_.glsl)
    if (!written.forall(VulkanReflection.channelsOf.contains) || written.map(VulkanReflection.channelsOf(_)).sum < channels) {
      val place = if (index == 0) s"location = $location" else s"location = $location, index = $index"
      refuse(s"$why, and the shader writes ${if (written.isEmpty) "nothing" else written.mkString("`", "`, `", "`")} there: " +
        s"it needs `layout($place) out ${VulkanReflection.channelsOf.find(_(1) == channels).get(0)}`")
    }
  }

  private def outputs: ArraySeq[(location: Int, index: Int, glsl: String)] = {
    module.variables.filter(variable => variable.storageClass == SpvStorageClassOutput && variable.location >= 0).flatMap { variable =>
      variable.kind match {
        case SpirvType.Repeated(element, length, _) => (0 until length).map(i => (location = variable.location + i, index = variable.index, glsl = module.nameOf(element)))
        case kind => Seq((location = variable.location, index = variable.index, glsl = module.nameOf(kind)))
      }
    }
  }

  /** throws if the stage takes push constants and would read `struct` otherwise than it is written */
  def requirePushOf(struct: GpuStruct[?]): Unit = {
    if (pushed != null) new StructComparison(module).difference(struct, pushed).foreach { difference =>
      refuse(s"${struct.kind.glsl} is not what the shader takes, $difference. Put GpuStruct[${struct.kind.glsl}].glsl into its text")
    }
  }

  private def requireOfTable(variable: SpirvVariable): Unit = {
    // glslang gives a length to an array that is indexed by constants alone
    val isOfTable = variable.set == 0 && (variable.kind match {
      case SpirvType.Repeated(SpirvType.Plain(glsl, _), _, _) =>
        VulkanTableArray.values.exists(array => array.binding == variable.binding && array.glsl == glsl)
      case _ => false
    })
    if (!isOfTable) {
      refuse(s"`${module.nameOf(variable.kind)} ${variable.name}` at the set ${variable.set}, binding ${variable.binding} is not in the table: " +
        "a texture, a sampler and a storage image are declared by VulkanTable.glsl, all else is reached by an address in the push constants")
    }
  }

  private def refuse(why: String): Nothing = throw new IllegalArgumentException(s"$stage: $why")
}


private[vulkan] object VulkanReflection {
  /** what a colour is written by */
  private val channelsOf = Map("float" -> 1, "vec2" -> 2, "vec3" -> 3, "vec4" -> 4)

  private val descriptors = Set(SpvStorageClassUniformConstant, SpvStorageClassUniform, SpvStorageClassStorageBuffer, SpvStorageClassAtomicCounter)
}
