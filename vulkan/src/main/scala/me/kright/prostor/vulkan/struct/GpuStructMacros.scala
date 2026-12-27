package me.kright.prostor.vulkan.struct

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq
import scala.quoted.*

/** Where the inline methods of [[GpuStruct]] enter the compiler: [[GpuKinds]] tells what the type is, [[WriteCode]] and [[ReadCode]] make
 * code of that, [[GpuKindExpr]] carries the kind over to the running program. */
private[struct] object GpuStructMacros {
  def derived[T: Type](using Quotes): Expr[GpuStruct[T]] = {
    val kind = GpuKindExpr(GpuKinds.ofStruct[T])
    val targets = Varargs(GpuKinds.targetsOf[T])
    '{ GpuStruct.make[T]($kind, () => ArraySeq[GpuStruct[?]]($targets*)) }
  }

  def sizeOf[T: Type](using Quotes): Expr[Int] = Expr(GpuKinds.of[T].size)

  def write[T: Type](value: Expr[T], segment: Expr[MemorySegment], offset: Expr[Long])(using Quotes): Expr[Unit] = {
    WriteCode.write(value, GpuKinds.of[T], new SegmentCode(segment, offset, 0))
  }

  def read[T: Type](segment: Expr[MemorySegment], offset: Expr[Long])(using Quotes): Expr[T] = {
    ReadCode.read[T](GpuKinds.of[T], new SegmentCode(segment, offset, 0))
  }
}
