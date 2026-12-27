package me.kright.prostor.vulkan.struct

import scala.collection.mutable

/** The text a shader includes to read the same bytes. */
object GlslStructs {
  /** the structures, those inside them and the blocks their addresses point to, each once */
  def text(structs: GpuStruct[?]*): String = {
    val declared = mutable.LinkedHashMap[String, GpuKind.Struct]()
    val blocks = mutable.LinkedHashMap[String, String]()

    val added = mutable.Set[GpuKind]()

    def add(struct: GpuStruct[?]): Unit = {
      if (added.add(struct.kind)) {
        declare(struct.kind, struct.targets)
        struct.targets.foreach(add)
      }
    }

    def declare(kind: GpuKind, targets: Seq[GpuStruct[?]]): Unit = kind match {
      case GpuKind.Repeated(element, _) => declare(element, targets)
      case GpuKind.Address(target) => blocks(kind.glsl) = blockOf(kind.glsl, "readonly buffer", target, targets)
      case GpuKind.Output(target) => blocks(kind.glsl) = blockOf(kind.glsl, "buffer", target, targets)
      case struct: GpuKind.Struct =>
        struct.members.foreach(member => declare(member.kind, targets))
        val known = declared.getOrElseUpdate(struct.name, struct)
        require(known.members == struct.members, s"two structures are named ${struct.name} in GLSL: ${known.scalaType} and ${struct.scalaType}")
      case _ =>
    }

    structs.foreach(add)
    (if (blocks.isEmpty) "" else "#extension GL_EXT_buffer_reference : require\n") +
      blocks.keys.map(block => s"layout(buffer_reference) buffer $block;\n").mkString +
      declared.values.map(textOf).mkString +
      blocks.values.mkString
  }

  private def textOf(struct: GpuKind.Struct): String = {
    struct.members.map(member => s"  ${member.kind.glsl} ${member.name};\n").mkString(s"struct ${struct.name} {\n", "", "};\n")
  }

  private def blockOf(name: String, access: String, target: String, targets: Seq[GpuStruct[?]]): String = {
    val align = targets.find(_.kind.glsl == target).get.kind.align
    s"layout(buffer_reference, std430, buffer_reference_align = $align) $access $name { $target at[]; };\n"
  }
}
