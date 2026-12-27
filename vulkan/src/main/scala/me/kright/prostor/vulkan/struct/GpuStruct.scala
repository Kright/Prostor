package me.kright.prostor.vulkan.struct

import me.kright.gametools.mathutil.FastRange

import java.lang.foreign.MemorySegment
import scala.annotation.publicInBinary
import scala.collection.immutable.ArraySeq

/**
 * A type laid out by std430: `final case class Lamp(place: Pga3dPoint, radius: Float) derives GpuStruct`. It is only derived, never
 * written by hand, so the layout, the text and the bytes cannot differ.
 *
 * | field | GLSL |
 * |---|---|
 * | `Float`, `Int`, [[UInt]] | `float`, `int`, `uint` |
 * | a case class of 2, 3 or 4 `Double`: `Pga3dPoint`, `Pga3dRotor`, a colour of one's own | `vec2`, `vec3`, `vec4`, in the order of its fields |
 * | [[IVec2]], [[IVec3]], [[IVec4]]; [[Mat4]], [[Affine3x4]] | `ivec2`, `ivec3`, `ivec4`; `mat4`, `mat3x4` |
 * | [[GpuAddress]] of `T`, [[GpuOutput]] of `T` | `TAt`, `TOut`: a reference to a block with `T at[]` |
 * | [[GpuUntypedAddress]] | `uvec2` |
 * | [[GpuTexture]] and the other [[GpuHandle]]s | `int` |
 * | a case class that derives `GpuStruct`, [[FixedArray]], [[Pad]] | a struct, an array, `uint` |
 *
 * A hole that std430 would leave does not compile.
 */
final class GpuStruct[T] private[struct](val kind: GpuKind, makeTargets: () => ArraySeq[GpuStruct[?]]) {
  /** what the addresses inside `T` point to; `T` itself may be among them */
  lazy val targets: ArraySeq[GpuStruct[?]] = makeTargets()

  def glsl: String = GlslStructs.text(this)
}


object GpuStruct {
  given GpuStruct[Float] = scalar(GpuKind.Float32)
  given GpuStruct[Int] = scalar(GpuKind.Int32)
  given GpuStruct[UInt] = scalar(GpuKind.UInt32)

  def apply[T](using struct: GpuStruct[T]): GpuStruct[T] = struct

  inline def derived[T]: GpuStruct[T] = ${ GpuStructMacros.derived[T] }

  /** in bytes, also the step from one element of an array to the next */
  inline def sizeOf[T]: Int = ${ GpuStructMacros.sizeOf[T] }

  /** A `value` made by its constructor in the call is not made at all, only its arguments are evaluated; a method between the two is
   * `inline` with an `inline value: T` itself.
   *
   * The code becomes a method of its own: past some 30 numbers written in one method HotSpot inlines no more constructors there
   * (`NodeCountInliningCutoff`), and every record after that would be allocated. */
  inline def write[T](inline value: T, segment: MemorySegment, offset: Long): Unit = {
    def writeOne(): Unit = writeHere[T](value, segment, offset)

    writeOne()
  }

  /** `count` values one after another; like [[write]] in all else */
  inline def writeAll[T](count: Int, segment: MemorySegment, offset: Long)(inline element: Int => T): Unit = {
    def writeEach(): Unit = {
      for (i <- FastRange(count)) {
        writeHere[T](element(i), segment, offset + i.toLong * sizeOf[T])
      }
    }

    writeEach()
  }

  inline def read[T](segment: MemorySegment, offset: Long): T = ${ GpuStructMacros.read[T]('segment, 'offset) }

  /** behind [[derived]]: scalac 3.9.0 finds no parameter of the constructor in code of a macro that is used in the module it is made in */
  @publicInBinary private[struct] def make[T](kind: GpuKind, makeTargets: () => ArraySeq[GpuStruct[?]]): GpuStruct[T] = new GpuStruct(kind, makeTargets)

  private inline def writeHere[T](inline value: T, segment: MemorySegment, offset: Long): Unit = ${ GpuStructMacros.write[T]('value, 'segment, 'offset) }

  private def scalar[T](kind: GpuKind): GpuStruct[T] = new GpuStruct(kind, () => ArraySeq.empty)
}
