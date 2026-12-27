package me.kright.prostor.scene

import org.scalatest.Assertions

import java.nio.file.{Files, Path}

/** Compares the listings of the documents of this module with the source of the suite that runs them. */
trait ReadmeListings extends Assertions {
  /** @param marker what one listing alone has */
  protected def requireListed(marker: String, document: String = "README.md"): Unit = {
    val readme = Path.of(document)
    if (!Files.exists(readme)) cancel("the sources are not here")
    val listings = """(?s)```scala\n(.*?)\n```""".r.findAllMatchIn(Files.readString(readme)).map(_.group(1).nn).toSeq
    val listing = listings.find(_.contains(marker)).get
    val source = Files.readString(Path.of(s"src/test/scala/me/kright/prostor/scene/${getClass.getSimpleName}.scala"))
    for (part <- listing.split("\n\n")) assert(plain(source).contains(plain(part)), part)
  }

  /** without indents, comments and `private` */
  private def plain(text: String): String = {
    text.linesIterator.map(_.replaceFirst(" +// .*", "").nn.trim.stripPrefix("private ")).mkString("\n")
  }
}
