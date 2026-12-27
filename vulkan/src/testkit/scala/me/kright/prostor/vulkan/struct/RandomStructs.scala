package me.kright.prostor.vulkan.struct

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** structures nobody would write, holes and all */
object RandomStructs {
  def next(random: Random): GpuStruct[?] = made(structOf(random, "Outer", depth = 2))

  /** the same names, sizes and offsets, and one field of another kind */
  def withOtherField(struct: GpuStruct[?], random: Random): GpuStruct[?] = made(otherKind(struct.kind, random))

  /** push constants with the address of an array of `struct` */
  def pushOf(struct: GpuStruct[?]): GpuStruct[?] = {
    new GpuStruct(GpuKind.struct("Root", "Root", Seq("rows" -> GpuKind.Address(struct.kind.glsl))), () => ArraySeq(struct))
  }

  private def made(kind: GpuKind): GpuStruct[?] = new GpuStruct(kind, () => ArraySeq(GpuStruct[Range]))

  private def otherKind(kind: GpuKind, random: Random): GpuKind = {
    import GpuKind.*
    kind match {
      case Struct(name, scalaType, members) =>
        val changed = random.nextInt(members.length)
        struct(name, scalaType, members.zipWithIndex.map((member, i) => member.name -> (if (i == changed) otherKind(member.kind, random) else member.kind)))
      case Repeated(element, length) => Repeated(otherKind(element, random), length)
      case Float32 => Int32
      case Int32 | Handle(_) => UInt32
      case UInt32 | Padding(4) => Float32
      case Padding(bytes) => Repeated(Float32, bytes / 4)
      case Address(target) => Output(target)
      case Output(target) => Address(target)
      case UntypedAddress => FloatVector(2)
      case FloatVector(length) => IntVector(length)
      case IntVector(length) => FloatVector(length)
      case Matrix4 => Repeated(FloatVector(4), 4)
      case Affine => Repeated(FloatVector(4), 3)
    }
  }

  private def structOf(random: Random, name: String, depth: Int): GpuKind.Struct = {
    GpuKind.struct(name, name, (0 until 1 + random.nextInt(7)).map(i => s"m$i" -> kindOf(random, s"$name$i", depth)))
  }

  private def kindOf(random: Random, name: String, depth: Int): GpuKind = {
    import GpuKind.*
    random.nextInt(if (depth > 0) 17 else 13) match {
      case 0 => Float32
      case 1 => if (random.nextBoolean()) Int32 else Handle(GpuHandleKind.Texture)
      case 2 => UInt32
      case 3 => if (random.nextBoolean()) Address("Range") else Output("Range")
      case 4 | 5 | 6 => FloatVector(2 + random.nextInt(3))
      case 7 | 8 => IntVector(2 + random.nextInt(3))
      case 9 => Matrix4
      case 10 => Affine
      case 11 => Padding(4 + 4 * random.nextInt(3))
      case 12 => UntypedAddress
      case 13 | 14 => structOf(random, name, depth - 1)
      case _ => kindOf(random, name, depth - 1) match {
        case padding: Padding => padding
        case element => Repeated(element, 1 + random.nextInt(4))
      }
    }
  }
}
