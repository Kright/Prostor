package me.kright.prostor.scene.gpu

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.{SceneNode, given}

import java.util.BitSet
import scala.collection.mutable.ArrayBuffer

/** Moves nodes, and tells once for all moves where they and all below them stand. The cost follows what has moved; a move to where a node
 * is already is none. One thread at a time. */
final class NodeMoves {
  private val moved = new java.util.ArrayList[SceneNode]()
  /** in the world, of a block of stands, for each level of the tree that is walked */
  private val levels = ArrayBuffer[FlatArray[Placement]]()
  private val copied = FlatArray[Placement](NodeMoves.blockSize)

  /** keeps the scale */
  inline def move(node: SceneNode, pose: Pga3dMotor): Unit = {
    requireOnePlace(node)
    move(node, 0, pose, scaleOf(node, 0))
  }

  /** @param place relative to the parent */
  inline def move(node: SceneNode, place: Placement): Unit = {
    requireOnePlace(node)
    move(node, 0, place.pose, place.scale)
  }

  /** keeps the scale */
  inline def move(root: SceneNode, stand: Int, pose: Pga3dMotor): Unit = {
    requireStand(root, stand)
    move(root, stand, pose, scaleOf(root, stand))
  }

  /** @param stand which of the places of a root */
  inline def move(root: SceneNode, stand: Int, place: Placement): Unit = {
    requireStand(root, stand)
    move(root, stand, place.pose, place.scale)
  }

  private inline def move(node: SceneNode, stand: Int, pose: Pga3dMotor, scale: Double): Unit = {
    move(node, stand, pose.s, pose.wx, pose.wy, pose.wz, pose.xy, pose.xz, pose.yz, pose.i, scale)
  }

  // By numbers: HotSpot does not inline a call that is rare beside others, nor one that it has compiled into much code of its own, and a
  // place made to be its argument would then be allocated.
  private def move(node: SceneNode, stand: Int, s: Double, wx: Double, wy: Double, wz: Double, xy: Double, xz: Double, yz: Double, i: Double,
                   scale: Double): Unit = {
    NodeMoves.requirePlace(node, s, wx, wy, wz, xy, xz, yz, i, scale)
    val before = node.places(stand)
    val pose = before.pose
    val isThere = pose.s == s && pose.wx == wx && pose.wy == wy && pose.wz == wz && pose.xy == xy && pose.xz == xz && pose.yz == yz &&
      pose.i == i && before.scale == scale
    if (!isThere) {
      node.moveCount += 1
      node.places(stand) = Placement(Pga3dMotor(s = s, wx = wx, wy = wy, wz = wz, xy = xy, xz = xz, yz = yz, i = i), scale)
      if (node.places.size == 1) touch(node) else markStand(node, stand)
    }
  }

  private def scaleOf(node: SceneNode, stand: Int): Double = node.places(stand).scale

  /** the next [[walk]] tells of `node` and all below it, moved or not */
  def touch(node: SceneNode): Unit = {
    node.isMoved = true
    list(node)
  }

  /** those moved since the last [[walk]], without what stands below them */
  private[scene] inline def eachMoved(inline body: SceneNode => Unit): Unit = {
    for (i <- FastRange(moved.size)) body(moved.get(i))
  }

  /** tells of each object that is moved or stands below a moved node once */
  def walk(visitor: NodeVisitor): Unit = {
    for (i <- FastRange(moved.size)) {
      val node = moved.get(i)
      val stands = node.movedStands
      if (stands != null) {
        if (!node.isMoved) tellStands(node, stands, visitor)
        stands.clear()
      }
    }
    for (i <- FastRange(moved.size)) {
      val node = moved.get(i)
      if (node.isMoved && !isBelowMoved(node)) tellStands(node, 0, node.standCount, isWhole = true, visitor)
      node.isListed = false
    }
    moved.clear()
  }

  private def markStand(root: SceneNode, stand: Int): Unit = {
    val stands = root.movedStands
    if (stands != null) stands.set(stand)
    else {
      val made = new BitSet(root.standCount)
      made.set(stand)
      root.movedStands = made
    }
    list(root)
  }

  private def list(node: SceneNode): Unit = {
    if (!node.isListed) moved.add(node)
    node.isListed = true
  }

  // not `require`: once it has refused anything HotSpot allocates its message, a closure, at each call
  private def requireOnePlace(node: SceneNode): Unit = {
    if (node.places.size != 1) throw new IllegalArgumentException(s"$node stands at ${node.places.size} places, name the one that moves")
  }

  private def requireStand(root: SceneNode, stand: Int): Unit = {
    if (root.parent != null) throw new IllegalArgumentException(s"$root has no stands of its own, it stands where its parent does")
    if (stand < 0 || stand >= root.standCount) {
      throw new IllegalArgumentException(s"$root stands at ${root.standCount} places and is asked to move at the place $stand, they count from 0")
    }
  }

  private def isBelowMoved(node: SceneNode): Boolean = {
    var above = node.parent
    while (above != null) {
      if (above.isMoved) return true
      above = above.parent
    }
    false
  }

  private def tellStands(root: SceneNode, stands: BitSet, visitor: NodeVisitor): Unit = {
    var first = stands.nextSetBit(0)
    while (first >= 0) {
      val end = stands.nextClearBit(first)
      tellStands(root, first, end - first, isWhole = false, visitor)
      first = stands.nextSetBit(end)
    }
  }

  /** @param isWhole all stands, and what was moved below them too; else that is left to a walk of its own */
  private def tellStands(node: SceneNode, first: Int, count: Int, isWhole: Boolean, visitor: NodeVisitor): Unit = {
    var done = 0
    while (done < count) {
      val inBlock = Math.min(count - done, NodeMoves.blockSize)
      val level = placeFromRoot(node, first + done, inBlock)
      tell(node, first + done, inBlock, level, isWhole, visitor)
      done += inBlock
    }
  }

  /** puts the places of `node` and of all above it into [[levels]]
   *
   * @return its level */
  private def placeFromRoot(node: SceneNode, first: Int, count: Int): Int = {
    val parent = node.parent
    if (parent == null) {
      val worlds = levelOf(0)
      for (i <- FastRange(count)) worlds(i) = node.places(first + i)
      0
    } else {
      val level = placeFromRoot(parent, first, count) + 1
      placeBelow(node, count, level)
      level
    }
  }

  private def placeBelow(node: SceneNode, count: Int, level: Int): Unit = {
    val above = levelOf(level - 1)
    val worlds = levelOf(level)
    val place = node.places(0)
    for (i <- FastRange(count)) worlds(i) = above(i) * place
  }

  private def tell(node: SceneNode, first: Int, count: Int, level: Int, isWhole: Boolean, visitor: NodeVisitor): Unit = {
    if (isWhole) node.isMoved = false
    val copies = node.copies
    if (copies == null) visitor.placed(node, first, count, levelOf(level))
    else tellCopies(node, copies, first, count, levelOf(level), visitor)

    for (i <- FastRange(node.children.length)) {
      val child = node.children(i)
      if (isWhole || !child.isMoved) {
        placeBelow(child, count, level + 1)
        tell(child, first, count, level + 1, isWhole, visitor)
      }
    }
  }

  private def tellCopies(node: SceneNode, copies: FlatArray[Placement], first: Int, count: Int, stands: FlatArray[Placement], visitor: NodeVisitor): Unit = {
    var told = first * copies.size
    var filled = 0
    for (stand <- FastRange(count)) {
      for (copy <- FastRange(copies.size)) {
        copied(filled) = stands(stand) * copies(copy)
        filled += 1
        if (filled == NodeMoves.blockSize) {
          visitor.placed(node, told, filled, copied)
          told += filled
          filled = 0
        }
      }
    }
    if (filled > 0) visitor.placed(node, told, filled, copied)
  }

  private def levelOf(level: Int): FlatArray[Placement] = {
    while (levels.length <= level) levels += FlatArray[Placement](NodeMoves.blockSize)
    levels(level)
  }
}


object NodeMoves {
  /** 36 KB of places, so a tree of a few levels stays in the second cache */
  inline val blockSize = 512
  /** metres: of what is farther away a record cannot tell */
  private inline val farthest = 2147483648.0

  private[scene] inline def requirePlace(node: SceneNode, place: Placement): Unit = {
    val pose = place.pose
    requirePlace(node, pose.s, pose.wx, pose.wy, pose.wz, pose.xy, pose.xz, pose.yz, pose.i, place.scale)
  }

  private[scene] def requirePlace(node: SceneNode, s: Double, wx: Double, wy: Double, wz: Double, xy: Double, xz: Double, yz: Double, i: Double,
                                  scale: Double): Unit = {
    val ofRotor = s * s + xy * xy + xz * xz + yz * yz
    val ofHalfTheWay = wx * wx + wy * wy + wz * wz + i * i
    // false for what is not a number, too
    val isNear = ofRotor + ofHalfTheWay < farthest * farthest / 4
    if (!isNear || !(scale < Double.PositiveInfinity)) {
      val origin = Pga3dMotor(s = s, wx = wx, wy = wy, wz = wz, xy = xy, xz = xz, yz = yz, i = i).origin
      throw new IllegalArgumentException(s"$node is to stand at $origin, of a scale $scale: a place is finite, within 2^31 m of zero")
    }
  }
}
