package me.kright.prostor.model

import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Finds a node of a tree by its name, or by the end of its path when the name repeats: "wheel_fl", "front/wheel". A whole path goes
 * first. */
object NodePaths {
  private inline val listedAtMost = 50

  def find[N](root: N, path: String)(nameOf: N => String)(childrenOf: N => ArraySeq[N]): N = findAmong(ArraySeq.untagged(root), path)(nameOf)(childrenOf)

  /** the same in several trees at once */
  def findAmong[N](roots: ArraySeq[N], path: String)(nameOf: N => String)(childrenOf: N => ArraySeq[N]): N = {
    val all = mutable.ArrayBuffer.empty[(path: String, node: N)]

    def collect(node: N, itsPath: String): Unit = {
      all += ((path = itsPath, node = node))
      childrenOf(node).foreach(child => collect(child, s"$itsPath/${nameOf(child)}"))
    }

    roots.foreach(root => collect(root, nameOf(root)))
    val whole = all.filter(_.path == path)
    val found = if (whole.nonEmpty) whole else all.filter(_.path.endsWith(s"/$path"))

    if (found.isEmpty) throw NoSuchElementException(s"no node is called '$path', there are ${if (all.isEmpty) "none" else listed(all.map(_.path))}")
    if (found.size > 1) throw NoSuchElementException(s"'$path' may be ${listed(found.map(_.path))}")
    found(0).node
  }

  private def listed(paths: collection.Seq[String]): String = {
    paths.take(listedAtMost).mkString(", ") + (if (paths.size > listedAtMost) s" and ${paths.size - listedAtMost} more" else "")
  }
}
