package me.kright.prostor.scene

import me.kright.gametools.flatarray.{FlatArray, FlatMutableView}
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.{Node, NodePaths, Placement}
import me.kright.prostor.scene.gpu.{ObjectTable, PlacedPart, VersionsBall}

import java.util.BitSet
import scala.collection.immutable.ArraySeq

/** A node of a model that stands in a scene, at one place or, as a tree of a forest, at many. Moved by [[Scene.move]].
 *
 * @param places relative to the parent; one for each stand in a root, a single one for all stands in the nodes below it
 * @param copies relative to the node: its parts, but not its children, are repeated at each of them, at every stand
 * @param makeParts   is given this node
 * @param makeChildren is given this node as the parent */
final class SceneNode(val name: String,
                      val parent: SceneNode | Null,
                      val places: FlatArray[Placement],
                      val copies: FlatArray[Placement] | Null,
                      makeParts: SceneNode => ArraySeq[ScenePart],
                      makeChildren: SceneNode => ArraySeq[SceneNode]) derives CanEqual {
  val standCount: Int = if (parent == null) places.size else parent.standCount

  /** of each part: the copies of the first stand, then those of the next one */
  val objectCount: Int = Math.multiplyExact(standCount, if (copies == null) 1 else copies.size)

  val parts: ArraySeq[ScenePart] = makeParts(this)
  private var ofChildren = makeChildren(this)

  /** null when it is in no scene */
  private[scene] var table: ObjectTable | Null = null
  /** A model that is still read is to come under it: a name that is not there may yet be. Set by who loads it. */
  var isAwaited = false
  /** grows whenever [[Scene.move]] puts it, or one of its stands, elsewhere */
  private[scene] var moveCount = 0L
  /** of a root: the number of its first stand among the trees of the scene */
  private[scene] var firstTree = 0
  /** of its first stand, -1 while it has none of its own: [[ObjectTable.separate]] */
  private[scene] var group = -1
  // set by [[Scene]], for all below it too
  private[scene] var isShown = true
  /** -1, or while no view shows it, for it waits for its versions: the time of [[ReadyVersions]] when it came */
  private[scene] var waitsSince = -1
  /** of [[ReadyVersions]], when [[Scene.letStand]] was asked last */
  private[scene] var waitedAt = -1
  /** a sum of [[ViewKind]]`.bit` */
  private[scene] var seenIn = ViewKind.all
  /** -1 where the distance chooses */
  private[scene] var fixedVersion = -1
  /** null for that of the node above */
  private[scene] var lod: NodeLod | Null = null
  /** of the mirrors at it and below it, in its space: [[SceneMirrors.turn]] */
  private[scene] var mirrorAim: MirrorAim | Null = null
  /** while its [[lod]] says that `childrenAreVersions` */
  private[scene] var versionsBall: VersionsBall | Null = null

  // the notes of [[NodeMoves]]
  private[scene] var isListed = false
  /** at all its stands */
  private[scene] var isMoved = false
  /** the stands of a root that were moved one by one, null before the first */
  private[scene] var movedStands: BitSet | Null = null

  /** those of the model, then what was put under this node */
  def children: ArraySeq[SceneNode] = ofChildren

  def root: SceneNode = {
    val above = parent
    if (above == null) this else above.root
  }

  /** @param path of a node here or below, as in the model: "wheel_fl", or "front/wheel" when a name repeats */
  def node(path: String): SceneNode = NodePaths.find(this, path)(_.name)(_.children)

  /** where it stands in the world now, by all moves so far
   *
   * @param stand which of the places of its root */
  def inWorld(stand: Int = 0): Placement = {
    val above = parent
    if (above == null) places(stand) else above.inWorld(stand) * places(0)
  }

  /** [[inWorld]] put at `i`, without an object: for one who asks in each frame */
  def writeInWorld(into: FlatMutableView[Placement], i: Int, stand: Int = 0): Unit = {
    var node: SceneNode | Null = this
    into(i) = Placement.id
    while (node != null) {
      into(i) = node.places(if (node.parent == null) stand else 0) * into(i)
      node = node.parent
    }
  }

  /** Around all that it draws and the nodes below it do, by the boxes of the meshes, in the world now; null if nothing is drawn. It walks over all of them.
   *
   * @param stand which of the places of its root */
  def box(stand: Int = 0): Pga3dAABB | Null = {
    val around = addBox(Placement.noBox, inWorld(stand))
    if (around.min.x <= around.max.x) around else null
  }

  private def addBox(before: Pga3dAABB, place: Placement): Pga3dAABB = {
    var around = before
    for (part <- parts) {
      if (copies == null) around = around.union(place.around(part.mesh.mesh.box))
      else copies.foreach(copy => around = around.union((place * copy).around(part.mesh.mesh.box)))
    }
    children.foldLeft(around)((all, child) => child.addBox(all, place * child.places(0)))
  }

  /** in a scene, neither removed nor hidden by [[Scene.show]], nor is a node above it */
  def isSeen: Boolean = isInScene && nearestAbove(!_.isShown) == null

  def isInScene: Boolean = table != null

  /** `node` is this one, or one above it */
  def isWithin(node: SceneNode): Boolean = nearestAbove(_ eq node) != null

  /** another number after each move of it or of a node above it, at any of its stands: cheaper to ask than where it stands */
  def moves: Long = {
    var sum = 0L
    var node: SceneNode | Null = this
    while (node != null) {
      sum += node.moveCount
      node = node.parent
    }
    sum
  }

  /** this node or the nearest above it that is so, null if none is */
  private[scene] def nearestAbove(isSo: SceneNode => Boolean): SceneNode | Null = {
    var node: SceneNode | Null = this
    while (node != null && !isSo(node)) node = node.parent
    node
  }

  /** this node or the nearest above it whose children are versions of one thing */
  private[scene] def versionsAbove: SceneNode | Null = nearestAbove(node => node.lod match {
    case own: NodeLod => own.childrenAreVersions
    case null => false
  })

  private[scene] def hasMirrors: Boolean = parts.exists(_.mirror != null) || children.exists(_.hasMirrors)

  /** which child of `node` it is or stands below, the last one if it is still to be attached */
  private[scene] def versionBelow(node: SceneNode): Int = {
    val child = nearestAbove(_.parent eq node).nn
    val number = node.children.indexWhere(_ eq child)
    if (number >= 0) number else node.children.size
  }

  /** what is drawn at it and below it for one of the places of its root; while it is in a scene */
  private[scene] def placedAt(stand: Int): ArraySeq[PlacedPart] = {
    val count = objectCount / standCount
    parts.map(part => PlacedPart(part, part.firstSlot + stand * count, count, part.chain, part.mesh.streams)) ++ children.flatMap(_.placedAt(stand))
  }

  private[scene] def attach(child: SceneNode): Unit = ofChildren :+= child

  private[scene] def detach(child: SceneNode): Unit = ofChildren = ofChildren.filter(_ ne child)

  override def toString: String = if (parent == null) name else s"$parent/$name"
}


object SceneNode {
  given CanEqual[SceneNode | Null, Null] = CanEqual.derived

  /** The tree of `root` at each of `places`, which it keeps and changes.
   *
   * A root of a place of its own gets a node above it, so that a program moves the model and not its root.
   *
   * @param under   the parent of the root, which has one place then
   * @param partsOf of each node of the tree, made of one of the model */
  def apply(root: Node, places: FlatArray[Placement], under: SceneNode | Null = null)(partsOf: (SceneNode, Node) => ArraySeq[ScenePart]): SceneNode = {
    require(places.size > 0, s"${root.name} is to stand at no place")

    def mirrored(nodes: ArraySeq[Node])(parent: SceneNode): ArraySeq[SceneNode] = nodes.map { node =>
      new SceneNode(node.name, parent, FlatArray.from(ArraySeq(node.place)), node.copies, partsOf(_, node), mirrored(node.children))
    }

    if (root.place == Placement.id) new SceneNode(root.name, under, places, root.copies, partsOf(_, root), mirrored(root.children))
    else new SceneNode(root.name, under, places, copies = null, _ => ArraySeq.empty, mirrored(ArraySeq(root)))
  }

  /** a node of no model: others hang on it, or a program asks where it is */
  def empty(name: String, place: Placement, under: SceneNode | Null): SceneNode = {
    new SceneNode(name, under, FlatArray.from(ArraySeq(place)), copies = null, _ => ArraySeq.empty, _ => ArraySeq.empty)
  }
}
