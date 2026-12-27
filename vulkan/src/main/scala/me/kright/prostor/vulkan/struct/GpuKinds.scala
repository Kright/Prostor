package me.kright.prostor.vulkan.struct

import scala.quoted.*

/** Which [[GpuKind]] a type of Scala is; what has none is refused at the field it stands in. */
private[struct] object GpuKinds {
  /** of a type that has a `GpuStruct` */
  def of[T: Type](using Quotes): GpuKind = {
    import quotes.reflect.*

    if (Expr.summon[GpuStruct[T]].isEmpty) report.errorAndAbort(s"${Type.show[T]} has no GpuStruct: derive it")
    kindOf(TypeRepr.of[T], Position.ofMacroExpansion, Type.show[T], outer = Nil)
  }

  /** of a type whose `GpuStruct` is being derived; as there is no other way to get one, holes are looked for here alone */
  def ofStruct[T: Type](using Quotes): GpuKind.Struct = {
    import quotes.reflect.*

    val struct = structOf(TypeRepr.of[T], outer = Nil)
    val fields = fieldTypes(TypeRepr.of[T].dealias)
    for ((i, message) <- GpuHoles.of(struct)) {
      val (field, _) = fields(i)
      report.error(message, positionOf(field))
    }
    struct
  }

  /** the structures behind the addresses of `T` */
  def targetsOf[T: Type](using Quotes): List[Expr[GpuStruct[?]]] = {
    targetsIn(quotes.reflect.TypeRepr.of[T])
  }

  def fieldTypes(using q: Quotes)(tpe: q.reflect.TypeRepr): List[(q.reflect.Symbol, q.reflect.TypeRepr)] = {
    tpe.typeSymbol.caseFields.map(field => (field, tpe.memberType(field).dealias))
  }

  /** @param at    where an error is shown
   *  @param label the field an error names
   *  @param outer the structures this type is a part of */
  private def kindOf(using q: Quotes)(tpe: q.reflect.TypeRepr, at: q.reflect.Position, label: String, outer: List[q.reflect.TypeRepr]): GpuKind = {
    import q.reflect.*

    def refuse(why: String): Nothing = report.errorAndAbort(s"$label: $why", at)

    tpe.dealias.asType match {
      case '[Float] => GpuKind.Float32
      case '[Int] => GpuKind.Int32
      case '[UInt] => GpuKind.UInt32
      case '[GpuUntypedAddress] => GpuKind.UntypedAddress
      case '[IVec2] => GpuKind.IntVector(2)
      case '[IVec3] => GpuKind.IntVector(3)
      case '[IVec4] => GpuKind.IntVector(4)
      case '[Mat4] => GpuKind.Matrix4
      case '[Affine3x4] => GpuKind.Affine
      case '[Pad[n]] =>
        val bytes = constantOf[n]
        if (bytes <= 0 || bytes % 4 != 0) refuse(s"padding of $bytes bytes is not a positive multiple of 4")
        GpuKind.Padding(bytes)
      case '[FixedArray[t, n]] =>
        val length = constantOf[n]
        if (length <= 0) refuse(s"an array of $length elements: GLSL has none shorter than 1")
        GpuKind.Repeated(kindOf(TypeRepr.of[t], at, label, outer), length)
      case '[Double] => refuse("a Double is a float on the card: write Float, and toFloat where the value is given")
      case '[Boolean] => refuse("a Boolean has no layout in std430: write a bit of a UInt")
      case '[Long] => refuse("a Long is not written: the address of a buffer is a GpuAddress, a GpuOutput or a GpuUntypedAddress")
      case _ if isA[GpuHandle](tpe) => GpuKind.Handle(GpuHandleKind.valueOf(argumentOf(tpe).termSymbol.name))
      case _ if isA[GpuAddress](tpe) => GpuKind.Address(targetName(argumentOf(tpe)))
      case _ if isA[GpuOutput](tpe) => GpuKind.Output(targetName(argumentOf(tpe)))
      case '[t] =>
        if (isVector(tpe)) GpuKind.FloatVector(tpe.typeSymbol.caseFields.size)
        else if (Expr.summon[GpuStruct[t]].isDefined) structOf(tpe, outer)
        else refuse(s"${tpe.show} has no layout: a structure derives GpuStruct, a vector is a case class of 2, 3 or 4 Double")
    }
  }

  private def structOf(using q: Quotes)(declared: q.reflect.TypeRepr, outer: List[q.reflect.TypeRepr]): GpuKind.Struct = {
    import q.reflect.*

    val tpe = declared.dealias
    val symbol = tpe.typeSymbol
    if (symbol.isTypeParam || symbol.isAbstractType) {
      report.errorAndAbort(s"${tpe.show} is not known here: make the method inline, up to where the type is known; " +
        "a class with parameters gets a given for each of its types, `given GpuStruct[Pair[Float]] = GpuStruct.derived`")
    }
    if (!symbol.flags.is(Flags.Case) || symbol.caseFields.isEmpty) report.errorAndAbort(s"${tpe.show} is not a case class with fields")
    if (symbol.primaryConstructor.paramSymss.count(_.exists(_.isTerm)) > 1) {
      report.errorAndAbort(s"${tpe.show} has a second list of parameters, which are no fields: put them into the first")
    }
    if (outer.exists(_ =:= tpe)) report.errorAndAbort(s"${tpe.show} holds itself, so it has no size: refer to it by a GpuAddress")

    GpuKind.struct(symbol.name, tpe.show, fieldTypes(tpe).map { (field, fieldType) =>
      if (GlslWords.has(field.name)) report.errorAndAbort(s"${symbol.name}.${field.name}: `${field.name}` is a word of GLSL, give the field another name", positionOf(field))
      field.name -> kindOf(fieldType, positionOf(field), s"${symbol.name}.${field.name}", tpe :: outer)
    })
  }

  private def targetsIn(using q: Quotes)(tpe: q.reflect.TypeRepr): List[Expr[GpuStruct[?]]] = tpe.dealias.asType match {
    case '[FixedArray[t, n]] => targetsIn(q.reflect.TypeRepr.of[t])
    case _ if isA[GpuAddress](tpe) || isA[GpuOutput](tpe) => argumentOf(tpe).asType match {
      case '[t] => List(target[t])
    }
    case _ => fieldTypes(tpe.dealias).flatMap((_, fieldType) => targetsIn(fieldType))
  }

  private def target[T: Type](using Quotes): Expr[GpuStruct[T]] = {
    import quotes.reflect.*

    Expr.summon[GpuStruct[T]].getOrElse(report.errorAndAbort(s"${Type.show[T]}, behind an address, has no GpuStruct: derive it, " +
      "and put a vector, a matrix or a handle into a structure of one field"))
  }

  private def targetName(using q: Quotes)(tpe: q.reflect.TypeRepr): String = tpe.asType match {
    case '[Float] => GpuKind.Float32.glsl
    case '[Int] => GpuKind.Int32.glsl
    case '[UInt] => GpuKind.UInt32.glsl
    case _ => tpe.typeSymbol.name
  }

  /** a pattern of a quoted type does not match an opaque type with an argument */
  private def isA[Opaque <: AnyKind : Type](using q: Quotes)(tpe: q.reflect.TypeRepr): Boolean = {
    import q.reflect.*

    tpe.dealias match {
      case AppliedType(constructor, _) => constructor =:= TypeRepr.of[Opaque]
      case _ => false
    }
  }

  private def argumentOf(using q: Quotes)(tpe: q.reflect.TypeRepr): q.reflect.TypeRepr = tpe.dealias.typeArgs.head.dealias

  private def isVector(using q: Quotes)(tpe: q.reflect.TypeRepr): Boolean = {
    import q.reflect.*

    val fields = fieldTypes(tpe.dealias)
    tpe.dealias.typeSymbol.flags.is(Flags.Case) && fields.size >= 2 && fields.size <= 4 &&
      fields.forall((_, fieldType) => fieldType =:= TypeRepr.of[Double])
  }

  private def constantOf[N: Type](using Quotes): Int = {
    import quotes.reflect.*

    TypeRepr.of[N].dealias match {
      case ConstantType(IntConstant(value)) => value
      case other => report.errorAndAbort(s"${other.show} must be a literal Int")
    }
  }

  /** the field itself when it is declared in the file being expanded */
  private def positionOf(using q: Quotes)(field: q.reflect.Symbol): q.reflect.Position = {
    import q.reflect.*

    val expansion = Position.ofMacroExpansion
    field.pos.filter(_.sourceFile.path == expansion.sourceFile.path).getOrElse(expansion)
  }
}
