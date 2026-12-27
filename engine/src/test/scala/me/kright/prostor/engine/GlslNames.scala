package me.kright.prostor.engine

import scala.collection.immutable.ArraySeq

/** What a text of GLSL declares outside of its functions, and what it asks others for. */
final class GlslNames(text: String) {
  private val code = """(?s)//[^\n]*|/\*.*?\*/|(?m)^#[^\n]*""".r.replaceAllIn(text, " ")
  private val outside = GlslNames.withoutBodies(code)
  private val words = """[A-Za-z_]\w*""".r.findAllIn(code).toSet
  private val called = """([A-Za-z_]\w*)\s*\(""".r.findAllMatchIn(code).map(_.group(1).nn).toSet

  /** as `// gives:` has them */
  val declarations: ArraySeq[String] = {
    def all(pattern: String, in: String = outside)(declaration: (String, String, String) => String): ArraySeq[String] = {
      pattern.r.findAllMatchIn(in).map(found => declaration(found.group(1).nn, found.group(2).nn, found.group(3).nn)).to(ArraySeq)
    }

    all("""(\w+)\s+(\w+)\s*\(([^)]*)\)\s*[{;]""")((result, name, parameters) => s"$result $name($parameters)").filterNot(_.startsWith("layout ")) ++
      all("""()struct\s+(\w+)()""")((_, name, _) => s"struct $name") ++
      all("""const\s+(\w+)\s+(\w+)\s*=()""")((kind, name, _) => s"const $kind $name") ++
      all("""(?m)^(\w+)[ ]+(\w+)\s*=()""")((kind, name, _) => s"$kind $name") ++
      all("""shared\s+(\w+)\s+(\w+)()""")((kind, name, _) => s"shared $kind $name") ++
      all("""uniform\s+Push\s*\{\s*(\w+)\s+(\w+);()""", in = code)((kind, name, _) => s"$kind $name") ++
      all("""(?:in|out)\s+(\w+)\s*\{\}\s*(\w+);()""")((kind, name, _) => s"$kind $name") ++
      all("""uniform\s+(?:writeonly\s+)?(\w+)\s+(\w+)\[\]()""")((kind, name, _) => s"$kind $name[]")
  }

  /** those of the names of `other` that this text uses and has not itself */
  def asksFor(other: GlslNames): Set[String] = {
    val own = declarations.map(GlslNames.nameOf).toSet
    other.declarations.filter(declaration => (if (declaration.contains('(')) called else words)(GlslNames.nameOf(declaration)))
      .map(GlslNames.nameOf).filterNot(own).toSet
  }
}


object GlslNames {
  def nameOf(declaration: String): String = """(\w+)(?:\[\]|\(.*\))?$""".r.findFirstMatchIn(declaration).get.group(1).nn

  private def withoutBodies(code: String): String = {
    val kept = new StringBuilder
    var depth = 0
    for (c <- code) {
      if (c == '}') depth -= 1
      if (depth == 0) kept += c
      if (c == '{') depth += 1
    }
    kept.toString
  }
}
