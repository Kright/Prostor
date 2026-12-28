package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.GpuKind
import org.lwjgl.util.spvc.Spv.*

import java.lang.foreign.ValueLayout.JAVA_INT
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** What a compiled shader declares: types with names and offsets, variables, blocks that are written. SPIRV-Cross is not asked: it does
 * not show writes, and it kills the JVM on a structure used by value and behind an address that refers to one that refers to itself. */
private[vulkan] final class SpirvModule(spirv: VulkanSpirv) {
  private val names = mutable.HashMap[Int, String]()
  private val memberNames = mutable.HashMap[(Int, Int), String]()
  /** by the id and the decoration, by the member too; 0 for one without a value */
  private val decorations = mutable.HashMap[(Int, Int), Int]()
  private val memberDecorations = mutable.HashMap[(Int, Int, Int), Int]()

  private val types = mutable.HashMap[Int, SpirvType]()
  private val targets = mutable.HashMap[Int, Int]()
  private val constants = mutable.HashMap[Int, Int]()

  /** the types of results by their ids */
  private val typeOfResult = mutable.HashMap[Int, Int]()
  /** pointers into what another pointer points to, with the constant that chooses the member */
  private val parts = mutable.HashMap[Int, (whole: Int, member: Int)]()
  private val written = ArrayBuffer[Int]()

  private val found = ArrayBuffer[SpirvVariable]()
  private val entries = ArrayBuffer[(model: Int, name: String)]()

  readAll()

  val variables: ArraySeq[SpirvVariable] = found.to(ArraySeq)

  /** `model` is `SpvExecutionModel…` */
  val entryPoints: ArraySeq[(model: Int, name: String)] = entries.to(ArraySeq)

  /** the blocks behind addresses that are declared `readonly` and written all the same: glslang lets it through */
  def writtenReadOnly: ArraySeq[String] = written.flatMap(readOnlyBlock).distinct.to(ArraySeq)

  def targetOf(pointer: SpirvType.Pointer): SpirvType = typeOf(targets(pointer.id))

  /** in GLSL */
  def nameOf(kind: SpirvType): String = kind match {
    case SpirvType.Plain(glsl, _) => glsl
    case SpirvType.Repeated(element, 0, _) => s"${nameOf(element)}[]"
    case SpirvType.Repeated(element, length, _) => GpuKind.arrayOf(nameOf(element), length)
    case SpirvType.Struct(name, _) => name
    case pointer: SpirvType.Pointer => nameOf(targetOf(pointer))
  }

  /** without padding at the end */
  def bytesOf(kind: SpirvType): Int = kind match {
    case SpirvType.Plain(_, bytes) => bytes
    case SpirvType.Repeated(_, length, stride) => length * stride
    case SpirvType.Struct(_, members) => members.map(member => member.offset + bytesOf(member.kind)).maxOption.getOrElse(0)
    case SpirvType.Pointer(_, _) => 8
  }

  private def word(i: Int): Int = spirv.words.getAtIndex(JAVA_INT, i)

  private def text(firstWord: Int): String = spirv.words.getString(firstWord * 4L)

  private def readAll(): Unit = {
    val size = (spirv.words.byteSize / 4).toInt
    require(size > SpirvModule.headerWords && word(0) == SpvMagicNumber, s"${spirv.name} is not SPIR-V")
    var i = SpirvModule.headerWords
    var opcode = 0
    while (i < size) {
      val length = word(i) >>> 16
      opcode = word(i) & 0xffff
      require(length > 0 && i + length <= size, s"${spirv.name} is cut or spoilt SPIR-V")
      read(opcode, i, length)
      i += length
    }
    require(opcode == SpvOpFunctionEnd, s"${spirv.name} is cut or spoilt SPIR-V")
  }

  private def read(opcode: Int, at: Int, length: Int): Unit = {
    def operand(k: Int): Int = word(at + k)

    def value(k: Int): Int = if (k < length) operand(k) else 0

    def result(first: Int = 1): Unit = typeOfResult(operand(first + 1)) = operand(first)

    opcode match {
      case SpvOpEntryPoint => entries += ((model = operand(1), name = text(at + 3)))
      case SpvOpName => names(operand(1)) = text(at + 2)
      case SpvOpMemberName => memberNames((operand(1), operand(2))) = text(at + 3)
      case SpvOpDecorate => decorations((operand(1), operand(2))) = value(3)
      case SpvOpMemberDecorate => memberDecorations((operand(1), operand(2), operand(3))) = value(4)

      case SpvOpTypeBool => types(operand(1)) = SpirvType.Plain("bool", 4)
      case SpvOpTypeInt => types(operand(1)) = SpirvType.Plain(intName(bits = operand(2), isSigned = operand(3) != 0), operand(2) / 8)
      case SpvOpTypeFloat => types(operand(1)) = SpirvType.Plain(floatName(bits = operand(2)), operand(2) / 8)
      case SpvOpTypeVector => types(operand(1)) = vector(typeOf(operand(2)), operand(3))
      case SpvOpTypeMatrix => types(operand(1)) = matrix(typeOf(operand(2)), columns = operand(3))
      case SpvOpTypeImage => types(operand(1)) = SpirvType.Plain(imageName(at), 0)
      case SpvOpTypeSampledImage => types(operand(1)) = SpirvType.Plain(nameOf(typeOf(operand(2))).replace("texture", "sampler"), 0)
      case SpvOpTypeSampler => types(operand(1)) = SpirvType.Plain("sampler", 0)
      case SpvOpTypeAccelerationStructureKHR => types(operand(1)) = SpirvType.Plain("accelerationStructureEXT", 0)
      case SpvOpTypeArray => types(operand(1)) = repeated(operand(1), operand(2), constants.getOrElse(operand(3), 1))
      case SpvOpTypeRuntimeArray => types(operand(1)) = repeated(operand(1), operand(2), length = 0)
      case SpvOpTypeStruct => types(operand(1)) = struct(operand(1), ArraySeq.tabulate(length - 2)(i => typeOf(operand(2 + i))))
      case SpvOpTypeForwardPointer => types(operand(1)) = SpirvType.Pointer(operand(1), operand(2))
      case SpvOpTypePointer =>
        types(operand(1)) = SpirvType.Pointer(operand(1), operand(2))
        targets(operand(1)) = operand(3)

      case SpvOpConstant | SpvOpSpecConstant => constants(operand(2)) = operand(3)
      case SpvOpVariable =>
        result()
        addVariable(id = operand(2), pointer = operand(1), storageClass = operand(3))

      case SpvOpAccessChain | SpvOpInBoundsAccessChain =>
        result()
        parts(operand(2)) = (operand(3), value(4))
      case SpvOpPtrAccessChain | SpvOpInBoundsPtrAccessChain =>
        result()
        parts(operand(2)) = (operand(3), value(5))
      case SpvOpStore | SpvOpCopyMemory | SpvOpCopyMemorySized | SpvOpAtomicStore => written += operand(1)
      case _ if SpirvModule.isAtomicUpdate(opcode) => written += operand(3)
      // the first word that names a type is that of the result, in every other instruction
      case _ if length > 2 && types.contains(operand(1)) => result()
      case _ =>
    }
  }

  private def typeOf(id: Int): SpirvType = types.getOrElse(id, SpirvType.Plain("a type unknown here", 0))

  private def repeated(id: Int, element: Int, length: Int): SpirvType = {
    SpirvType.Repeated(typeOf(element), length, decorations.getOrElse((id, SpvDecorationArrayStride), 0))
  }

  private def struct(id: Int, kinds: ArraySeq[SpirvType]): SpirvType = {
    SpirvType.Struct(names.getOrElse(id, "a structure without a name"), ArraySeq.tabulate(kinds.length) { i =>
      SpirvMember(
        name = memberNames.getOrElse((id, i), s"field $i without a name"),
        kind = kinds(i),
        offset = memberDecorations.getOrElse((id, i, SpvDecorationOffset), 0),
        isRowMajor = memberDecorations.contains((id, i, SpvDecorationRowMajor)),
        isReadOnly = memberDecorations.contains((id, i, SpvDecorationNonWritable)))
    })
  }

  private def addVariable(id: Int, pointer: Int, storageClass: Int): Unit = {
    val kind = typeOf(targets(pointer))
    val name = names.getOrElse(id, "")
    found += SpirvVariable(
      // a block without a name of its own is called by its type
      name = if (name.isEmpty) nameOf(kind) else name,
      kind = kind,
      storageClass = storageClass,
      set = decorations.getOrElse((id, SpvDecorationDescriptorSet), 0),
      binding = decorations.getOrElse((id, SpvDecorationBinding), 0),
      location = decorations.getOrElse((id, SpvDecorationLocation), -1),
      index = decorations.getOrElse((id, SpvDecorationIndex), 0))
  }

  private def readOnlyBlock(pointer: Int): Option[String] = parts.get(pointer).flatMap { part =>
    pointedTo(part.whole) match {
      case SpirvType.Struct(name, members) if constants.get(part.member).exists(members(_).isReadOnly) => Some(name)
      case _ => readOnlyBlock(part.whole)
    }
  }

  private def pointedTo(id: Int): SpirvType | Null = typeOfResult.get(id).map(typeOf) match {
    case Some(pointer: SpirvType.Pointer) => targetOf(pointer)
    case _ => null
  }

  private def intName(bits: Int, isSigned: Boolean): String = {
    val name = if (isSigned) "int" else "uint"
    if (bits == 32) name else s"$name${bits}_t"
  }

  private def floatName(bits: Int): String = if (bits == 32) "float" else if (bits == 64) "double" else s"float${bits}_t"

  private def vector(component: SpirvType, length: Int): SpirvType = {
    SpirvType.Plain(s"${prefixOf(nameOf(component))}vec$length", length * bytesOf(component))
  }

  private def matrix(column: SpirvType, columns: Int): SpirvType = {
    val name = nameOf(column)
    val rows = name.last.asDigit
    val shape = if (rows == columns) s"mat$columns" else s"mat${columns}x$rows"
    SpirvType.Plain(name.replace(s"vec$rows", shape), columns * (if (rows == 3) 4 else rows) * bytesOf(column) / rows)
  }

  private def imageName(at: Int): String = {
    val dimensions = word(at + 3)
    val isStorage = word(at + 7) == 2
    val format = word(at + 8)
    prefixOf(nameOf(typeOf(word(at + 2)))) + (if (isStorage) "image" else "texture") +
      SpirvModule.dimensions.getOrElse(dimensions, s" of the dimensions $dimensions") +
      (if (word(at + 6) != 0) "MS" else "") + (if (word(at + 5) != 0) "Array" else "") +
      (if (format != SpvImageFormatUnknown) " with a format" else "")
  }

  /** of a name in GLSL that is made of the name of a component: `ivec2`, `utexture2D` */
  private def prefixOf(component: String): String = component match {
    case "float" => ""
    case "int" | "uint" | "bool" | "double" => component.take(1)
    case other => s"$other "
  }
}


private[vulkan] object SpirvModule {
  private inline val headerWords = 5

  private val dimensions = Map(
    SpvDim1D -> "1D", SpvDim2D -> "2D", SpvDim3D -> "3D", SpvDimCube -> "Cube", SpvDimBuffer -> "Buffer", SpvDimSubpassData -> "SubpassData")

  private def isAtomicUpdate(opcode: Int): Boolean = {
    (opcode >= SpvOpAtomicExchange && opcode <= SpvOpAtomicXor) ||
      opcode == SpvOpAtomicFAddEXT || opcode == SpvOpAtomicFMinEXT || opcode == SpvOpAtomicFMaxEXT
  }
}
