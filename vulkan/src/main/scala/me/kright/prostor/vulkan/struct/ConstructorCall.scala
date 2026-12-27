package me.kright.prostor.vulkan.struct

import scala.quoted.*

/** `Lamp(place, 5f)` as it is written in a call of an inline method.
 *
 * @param arguments all of them, in the order of the fields
 * @param around    what is evaluated before them: named arguments in another order make values of their own */
private[struct] final class ConstructorCall(val arguments: List[Expr[Any]], val around: Expr[Unit] => Expr[Unit])

private[struct] object ConstructorCall {
  /** None if `value` is made otherwise, by an `apply` of one's own for one, or if the class does more than keep its arguments: a `require` in
   * its body must run. */
  def of[T: Type](value: Expr[T])(using Quotes): Option[ConstructorCall] = {
    import quotes.reflect.*
    given CanEqual[Symbol, Symbol] = CanEqual.derived

    val made = TypeRepr.of[T].dealias.typeSymbol

    def makes(method: Symbol): Boolean = method == made.primaryConstructor ||
      method.name == "apply" && method.flags.is(Flags.Synthetic) && method.owner == made.companionModule.moduleClass

    def find(term: Term, around: Expr[Unit] => Expr[Unit]): Option[ConstructorCall] = term match {
      case Inlined(_, Nil, inner) => find(inner, around)
      case Block(before, inner) => find(inner, code => around(Block(before, code.asTerm).asExprOf[Unit]))
      case Apply(method, arguments) if makes(method.symbol) =>
        Some(new ConstructorCall(arguments.map {
          case NamedArg(_, argument) => argument.asExpr
          case argument => argument.asExpr
        }, around))
      case _ => None
    }

    if (onlyKeeps(made)) find(value.asTerm, code => code) else None
  }

  private def onlyKeeps(using q: Quotes)(made: q.reflect.Symbol): Boolean = {
    import q.reflect.*

    val allowed = Set(made, defn.ObjectClass, defn.AnyClass, TypeRepr.of[Matchable].typeSymbol, TypeRepr.of[Product].typeSymbol,
      TypeRepr.of[Equals].typeSymbol, TypeRepr.of[java.io.Serializable].typeSymbol)
    made.flags.is(Flags.Case) && made.flags.is(Flags.NoInits) && made.typeRef.baseClasses.forall(allowed.contains)
  }
}
