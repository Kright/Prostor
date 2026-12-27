package me.kright.prostor.vulkan.struct

import me.kright.prostor.vulkan.struct.GpuKind.*

import scala.collection.immutable.ArraySeq
import scala.quoted.*

/** The code that makes a [[GpuKind]] known to the compiler again when the program runs. */
private[struct] object GpuKindExpr {
  def apply(kind: GpuKind)(using Quotes): Expr[GpuKind] = kind match {
    case Float32 => '{ Float32 }
    case Int32 => '{ Int32 }
    case UInt32 => '{ UInt32 }
    case Handle(table) => '{ Handle(GpuHandleKind.valueOf(${ Expr(table.toString) })) }
    case Address(target) => '{ Address(${ Expr(target) }) }
    case Output(target) => '{ Output(${ Expr(target) }) }
    case UntypedAddress => '{ UntypedAddress }
    case FloatVector(length) => '{ FloatVector(${ Expr(length) }) }
    case IntVector(length) => '{ IntVector(${ Expr(length) }) }
    case Matrix4 => '{ Matrix4 }
    case Affine => '{ Affine }
    case Padding(bytes) => '{ Padding(${ Expr(bytes) }) }
    case Repeated(element, length) => '{ Repeated(${ GpuKindExpr(element) }, ${ Expr(length) }) }
    case Struct(name, scalaType, members) =>
      val made = members.map(member => '{ GpuMember(${ Expr(member.name) }, ${ GpuKindExpr(member.kind) }, ${ Expr(member.offset) }) })
      '{ Struct(${ Expr(name) }, ${ Expr(scalaType) }, ArraySeq(${ Varargs(made) }*)) }
  }
}
