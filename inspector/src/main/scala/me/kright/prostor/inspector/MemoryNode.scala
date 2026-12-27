package me.kright.prostor.inspector

import me.kright.prostor.vulkan.sizeText

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The resources whose labels begin with this path, or are it.
 *
 * @param name  the last part of the path
 * @param depth 0 for a name inside no other */
private[inspector] final class MemoryNode(val name: String, val parent: MemoryNode | Null, val depth: Int) {
  private var inside: mutable.HashMap[String, MemoryNode] | Null = null
  private var byteSum = 0L
  private var resources = 0
  /** those of this very label */
  private var own = 0
  private var shapeOfOwn = ""
  /** whether what is inside is shown */
  var isOpen = false

  def bytes: Long = byteSum

  def count: Int = resources

  /** of the only resource of this label; how many there are if they are more */
  def shape: String = if (own > 1) s"$own of one label" else shapeOfOwn

  def hasInside: Boolean = inside != null

  /** null if there is none */
  def find(path: String): MemoryNode | Null = {
    val names = inside
    if (names == null) return null
    val slash = path.indexOf('/')
    if (slash < 0) return names.getOrElse(path, null)
    val child = names.getOrElse(path.substring(0, slash), null)
    if (child == null) null else child.find(path.substring(slash + 1))
  }

  /** the largest first; when all are counted */
  lazy val children: ArraySeq[MemoryNode] = {
    val found = inside
    if (found == null) ArraySeq.empty else found.values.to(ArraySeq).sorted(using MemoryNode.largestFirst)
  }

  /** as it is shown */
  lazy val texts: (room: String, count: String, shape: String) = (sizeText(bytes), if (own == count) "" else count.toString, shape)

  def path: String = if (parent == null || parent.parent == null) name else s"${parent.path}/$name"

  /** @param label its part from `start` is a path from here */
  def add(label: String, start: Int, bytes: Long, shape: String): Unit = {
    byteSum += bytes
    resources += 1
    if (start > label.length) {
      own += 1
      shapeOfOwn = shape
    } else {
      val slash = label.indexOf('/', start)
      val end = if (slash < 0) label.length else slash
      child(label.substring(start, end)).add(label, end + 1, bytes, shape)
    }
  }

  private def child(name: String): MemoryNode = {
    var known = inside
    if (known == null) {
      known = mutable.HashMap[String, MemoryNode]()
      inside = known
    }
    known.getOrElseUpdate(name, new MemoryNode(name, this, depth + 1))
  }
}


private object MemoryNode {
  private val largestFirst: Ordering[MemoryNode] = (a, b) => {
    val byRoom = java.lang.Long.compare(b.bytes, a.bytes)
    if (byRoom != 0) byRoom else a.name.compareTo(b.name)
  }
}
