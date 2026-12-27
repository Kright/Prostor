package me.kright.prostor

/** @param patterns names of artifacts; `lwjgl-*` is all that begin so */
final case class ThirdPartyRow(title: String, version: String, patterns: Vector[String]) {
  def names(library: ResolvedLibrary): Boolean =
    version == library.version && patterns.exists(pattern => if (pattern.endsWith("*")) library.name.startsWith(pattern.init) else library.name == pattern)
}
