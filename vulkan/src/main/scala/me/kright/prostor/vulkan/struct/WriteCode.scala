package me.kright.prostor.vulkan.struct

import scala.quoted.*

/** The code that writes a value field by field. All it is made of is evaluated before the first write, in the order of the call, for it may
 * read the very place it goes to. Structures and vectors made in the call itself are taken by their arguments and never made: HotSpot does
 * not always take such an object away. */
private[struct] object WriteCode {
  def write[T: Type](value: Expr[T], kind: GpuKind, to: SegmentCode)(using Quotes): Expr[Unit] = {
    evaluated(value, kind, to)(writes => Expr.block(writes, '{ () }))
  }

  /** @param next all that follows, made of the code that writes the value */
  private def evaluated[T: Type](value: Expr[T], kind: GpuKind, to: SegmentCode)(next: List[Expr[Unit]] => Expr[Unit])(using Quotes): Expr[Unit] = {
    (kind, ConstructorCall.of(value)) match {
      case (GpuKind.Padding(_), call) if call.isDefined || isDefault(value) => next(writes(value, kind, to))
      case (GpuKind.Struct(_, _, _) | GpuKind.FloatVector(_) | GpuKind.IntVector(_) | GpuKind.Affine, Some(call)) =>
        call.around(allEvaluated(call.arguments.zip(partsOf[T](kind, to)), Nil)(next))
      case _ => '{
        val made: T = $value
        ${ next(writes('made, kind, to)) }
      }
    }
  }

  private def allEvaluated(arguments: List[(Expr[Any], Part)], before: List[Expr[Unit]])(next: List[Expr[Unit]] => Expr[Unit])
                          (using Quotes): Expr[Unit] = arguments match {
    case Nil => next(before)
    case (argument, part) :: others => part.fieldType match {
      case '[t] => evaluated[t](argument.asExprOf[t], part.kind, part.to)(writes => allEvaluated(others, before ++ writes)(next))
    }
  }

  private def writes[T: Type](value: Expr[T], kind: GpuKind, to: SegmentCode)(using Quotes): List[Expr[Unit]] = {
    import quotes.reflect.*

    kind match {
      case GpuKind.Float32 => List(to.putFloat(0, value match {
        case '{ $x: Double } => '{ $x.toFloat }
        case _ => value.asExprOf[Float]
      }))
      case GpuKind.Int32 => List(to.putInt(0, value.asExprOf[Int]))
      case GpuKind.UInt32 | GpuKind.Handle(_) => List(to.putInt(0, '{ $value.asInstanceOf[Int] }))
      case GpuKind.Address(_) | GpuKind.Output(_) | GpuKind.UntypedAddress => List(to.putLong('{ $value.asInstanceOf[Long] }))
      case GpuKind.Matrix4 =>
        val matrix = value.asExprOf[Mat4]
        List.tabulate(16)(i => to.putFloat(i, '{ $matrix.matrix.data(${ Expr(SegmentCode.transposed(i)) }).toFloat }))
      case GpuKind.Padding(bytes) => List.tabulate(bytes / 4)(i => to.putInt(i, '{ 0 }))
      case GpuKind.Struct(_, _, _) | GpuKind.FloatVector(_) | GpuKind.IntVector(_) | GpuKind.Affine =>
        partsOf[T](kind, to).zip(GpuKinds.fieldTypes(TypeRepr.of[T].dealias)).flatMap { case (part, (field, _)) =>
          part.fieldType match {
            case '[t] => writes[t](Select(value.asTerm, field).asExprOf[t], part.kind, part.to)
          }
        }
      case GpuKind.Repeated(element, length) => Type.of[T] match {
        case '[FixedArray[t, n]] => List('{
          val elements = ${ value.asExprOf[FixedArray[t, n]] }.elements
          var i = 0
          while (i < ${ Expr(length) }) {
            val each = elements(i)
            val at = ${ to.element('i, stride = kind.size / length) }
            ${ write[t]('each, element, to.from('at)) }
            i += 1
          }
        })
      }
    }
  }

  /** the fields of a structure or a vector; none for all else */
  private def partsOf[T: Type](kind: GpuKind, to: SegmentCode)(using Quotes): List[Part] = {
    import quotes.reflect.*

    val fields = kind match {
      case GpuKind.Struct(_, _, members) => members.toList.map(member => (member.kind, member.offset))
      case GpuKind.FloatVector(length) => List.tabulate(length)(i => (GpuKind.Float32, 4 * i))
      case GpuKind.IntVector(length) => List.tabulate(length)(i => (GpuKind.Int32, 4 * i))
      case GpuKind.Affine => List.tabulate(12)(i => (GpuKind.Float32, 4 * i))
      case _ => Nil
    }
    fields.zip(GpuKinds.fieldTypes(TypeRepr.of[T].dealias)).map { case ((kind, offset), (_, fieldType)) =>
      new Part(fieldType.asType, kind, to.shifted(offset))
    }
  }

  /** a call without this argument */
  private def isDefault(value: Expr[Any])(using Quotes): Boolean = {
    import quotes.reflect.*
    value.asTerm.underlyingArgument.symbol.name.contains("$default$")
  }

  /** @param kind of a `Double` in a vector it is `Float32` */
  private final class Part(val fieldType: Type[?], val kind: GpuKind, val to: SegmentCode)
}
