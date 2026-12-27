package me.kright.prostor.vulkan.struct

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.quoted.*

/** The code that reads and writes numbers `start` bytes after `base`, a value known when the program runs. */
private[struct] final class SegmentCode(segment: Expr[MemorySegment], base: Expr[Long], start: Int) {
  def shifted(bytes: Int): SegmentCode = new SegmentCode(segment, base, start + bytes)

  def element(i: Expr[Int], stride: Int)(using Quotes): Expr[Long] = '{ ${ at(0) } + $i.toLong * ${ Expr(stride) } }

  def from(newBase: Expr[Long]): SegmentCode = new SegmentCode(segment, newBase, 0)

  def float(i: Int)(using Quotes): Expr[Float] = '{ $segment.get(ValueLayout.JAVA_FLOAT, ${ at(4 * i) }) }

  def int(i: Int)(using Quotes): Expr[Int] = '{ $segment.get(ValueLayout.JAVA_INT, ${ at(4 * i) }) }

  def long(using Quotes): Expr[Long] = '{ $segment.get(ValueLayout.JAVA_LONG, ${ at(0) }) }

  def putFloat(i: Int, x: Expr[Float])(using Quotes): Expr[Unit] = '{ $segment.set(ValueLayout.JAVA_FLOAT, ${ at(4 * i) }, $x) }

  def putInt(i: Int, x: Expr[Int])(using Quotes): Expr[Unit] = '{ $segment.set(ValueLayout.JAVA_INT, ${ at(4 * i) }, $x) }

  def putLong(x: Expr[Long])(using Quotes): Expr[Unit] = '{ $segment.set(ValueLayout.JAVA_LONG, ${ at(0) }, $x) }

  private def at(bytes: Int)(using Quotes): Expr[Long] = '{ $base + ${ Expr((start + bytes).toLong) } }
}


private[struct] object SegmentCode {
  /** the place of the element `i` of a 4x4 matrix when rows and columns change places */
  def transposed(i: Int): Int = i % 4 * 4 + i / 4
}
