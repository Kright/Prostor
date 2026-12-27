package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.{GpuKind, GpuMember, GpuStruct}
import org.lwjgl.util.spvc.Spv.SpvStorageClassPhysicalStorageBuffer

import scala.collection.mutable

/** Compares a type of Scala with a structure of a shader by the names, kinds and offsets of the fields, to the bottom: through the
 * addresses too. */
private[vulkan] final class StructComparison(module: SpirvModule) {
  /** elements behind addresses with their types in the shader: a structure may refer to itself */
  private val met = mutable.Set[(String, SpirvType)]()

  /** the first difference, none if the shader reads what is written */
  def difference(struct: GpuStruct[?], theirs: SpirvType): Option[String] = difference(struct.kind.glsl, struct.kind, struct.targets, theirs)

  /** @param path    of the value, for the message
   *  @param targets what the addresses inside `mine` point to */
  private def difference(path: String, mine: GpuKind, targets: Seq[GpuStruct[?]], theirs: SpirvType): Option[String] = {
    (mine, theirs) match {
      case (struct: GpuKind.Struct, SpirvType.Struct(_, members)) => ofMembers(path, struct, targets, members)
      case (GpuKind.Repeated(element, length), SpirvType.Repeated(theirElement, theirLength, stride))
        if length == theirLength && stride == mine.size / length => difference(s"$path[]", element, targets, theirElement)
      case (GpuKind.Address(target), pointer: SpirvType.Pointer) => ofBlock(path, targetNamed(target, targets), isOutput = false, pointer)
      case (GpuKind.Output(target), pointer: SpirvType.Pointer) => ofBlock(path, targetNamed(target, targets), isOutput = true, pointer)
      case _ => Option.when(mine.glsl != module.nameOf(theirs))(s"$path is `${mine.glsl}` and `${module.nameOf(theirs)}` in the shader")
    }
  }

  private def ofMembers(path: String, struct: GpuKind.Struct, targets: Seq[GpuStruct[?]], theirs: Seq[SpirvMember]): Option[String] = {
    if (struct.members.map(_.name) != theirs.map(_.name)) {
      return Some(s"the fields of $path are ${struct.members.map(_.name).mkString(", ")}, in the shader ${theirs.map(_.name).mkString(", ")}")
    }
    struct.members.iterator.zip(theirs).flatMap((mine, their) => ofMember(s"$path.${mine.name}", mine, targets, their)).nextOption()
  }

  private def ofMember(path: String, mine: GpuMember, targets: Seq[GpuStruct[?]], theirs: SpirvMember): Option[String] = {
    if (mine.offset != theirs.offset) Some(s"$path is at the byte ${mine.offset} and at ${theirs.offset} in the shader")
    else if (theirs.isRowMajor) Some(s"$path is row_major in the shader")
    else difference(path, mine.kind, targets, theirs.kind)
  }

  /** `buffer LampAt { Lamp at[]; }` */
  private def ofBlock(path: String, target: GpuStruct[?], isOutput: Boolean, pointer: SpirvType.Pointer): Option[String] = {
    val bytes = target.kind.size
    module.targetOf(pointer) match {
      case SpirvType.Struct(name, Seq(SpirvMember("at", SpirvType.Repeated(element, 0, stride), 0, false, isReadOnly)))
        if pointer.storageClass == SpvStorageClassPhysicalStorageBuffer =>
        if (isReadOnly == isOutput) Some(s"$path is a ${if (isOutput) "GpuOutput" else "GpuAddress"} and $name is ${if (isReadOnly) "" else "not "}readonly in the shader")
        else if (!met.add((target.kind.glsl, element))) None
        else difference(s"$path.at[]", target.kind, target.targets, element)
          .orElse(Option.when(stride != bytes)(s"an element of $path takes $bytes bytes and $stride in the shader"))
      case other => Some(s"$path is the address of `buffer { ${target.kind.glsl} at[]; }` and of `${module.nameOf(other)}` in the shader")
    }
  }

  private def targetNamed(name: String, targets: Seq[GpuStruct[?]]): GpuStruct[?] = targets.find(_.kind.glsl == name).get
}
