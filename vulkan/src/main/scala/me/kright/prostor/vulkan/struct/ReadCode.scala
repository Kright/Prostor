package me.kright.prostor.vulkan.struct

import me.kright.arrayview.ArrayView2dFlat

import scala.quoted.*
import scala.reflect.ClassTag

/** The code that makes a value again of what [[WriteCode]] has written. */
private[struct] object ReadCode {
  def read[T: Type](kind: GpuKind, from: SegmentCode)(using Quotes): Expr[T] = {
    import quotes.reflect.*

    val tpe = TypeRepr.of[T].dealias

    def construct(arguments: List[Expr[Any]]): Expr[T] = {
      val constructor = Select(New(Inferred(tpe)), tpe.typeSymbol.primaryConstructor)
      constructor.appliedToTypes(tpe.typeArgs).appliedToArgs(arguments.map(_.asTerm)).asExprOf[T]
    }

    def doubles(count: Int): List[Expr[Double]] = List.tabulate(count)(i => '{ ${ from.float(i) }.toDouble })

    kind match {
      case GpuKind.Float32 => from.float(0).asExprOf[T]
      case GpuKind.Int32 => from.int(0).asExprOf[T]
      case GpuKind.UInt32 | GpuKind.Handle(_) => '{ ${ from.int(0) }.asInstanceOf[T] }
      case GpuKind.Address(_) | GpuKind.Output(_) | GpuKind.UntypedAddress => '{ ${ from.long }.asInstanceOf[T] }
      case GpuKind.FloatVector(length) => construct(doubles(length))
      case GpuKind.Affine => construct(doubles(12))
      case GpuKind.IntVector(length) => construct(List.tabulate(length)(from.int))
      case GpuKind.Matrix4 =>
        val columns = doubles(16)
        val rows = List.tabulate(16)(i => columns(SegmentCode.transposed(i)))
        '{ Mat4(ArrayView2dFlat(Array[Double](${ Varargs(rows) }*), 4, 4)) }.asExprOf[T]
      case GpuKind.Padding(_) => construct(Nil)
      case GpuKind.Struct(_, _, members) =>
        construct(members.toList.zip(GpuKinds.fieldTypes(tpe)).map { case (member, (_, fieldType)) =>
          fieldType.asType match {
            case '[t] => read[t](member.kind, from.shifted(member.offset))
          }
        })
      case GpuKind.Repeated(element, length) => Type.of[T] match {
        case '[type n <: Int; FixedArray[t, n]] =>
          val tag = Expr.summon[ClassTag[t]].getOrElse(report.errorAndAbort(s"no ClassTag for ${Type.show[t]}"))
          '{
            given ClassTag[t] = $tag
            FixedArray[t, n](Array.tabulate(${ Expr(length) }) { i =>
              val at = ${ from.element('i, stride = kind.size / length) }
              ${ read[t](element, from.from('at)) }
            })(using ValueOf(${ Expr(length) }.asInstanceOf[n]))
          }.asExprOf[T]
      }
    }
  }
}
