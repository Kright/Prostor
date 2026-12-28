package me.kright.prostor.scene.gpu

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.scene.{DrawBucket, MaterialCoverage, NodeLod, PooledMesh, SceneMaterial, SceneMemory, SceneModel, SceneNode, ScenePart, SceneSizes, ViewKind, given}
import me.kright.prostor.scene.bones.BentMesh
import me.kright.prostor.scene.caster.CasterMotion
import me.kright.prostor.scene.cull.SceneBuckets
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanBuffer, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The objects of a scene: a slot each, the same in all three buffers, and its sphere on the CPU, of the vertices as they are in the mesh. One thread at a time; what it changes
 * goes to the GPU with [[changes]].
 *
 * @param leastRoom for [[room]]
 * @param hasMeshlets whether [[SceneBuckets.batchCount]] is counted, of versions of `leastMeshlets` */
final class ObjectTable(compiler: ShaderCompiler, sizes: SceneSizes = SceneSizes(), private var leastRoom: Int = 0, hasMeshlets: Boolean = false,
                        leastMeshlets: Int = SceneSizes.leastMeshlets)(using VulkanDevice) extends NodeVisitor, AutoCloseable {
  private val scope = new CloseableScope
  /** of the objects below `slots.end` those in holes have an empty chain */
  val slots: RangePool = new RangePool("scene/objects", limit = 1 << 26)
  val bounds: GrowingBuffer[VulkanBuffer[ObjectBounds]] = scope.addOrCloseScope(GrowingBuffer.of("scene/bounds", sizes.objects))
  val places: GrowingBuffer[VulkanBuffer[ObjectPlace]] = scope.addOrCloseScope(GrowingBuffer.of("scene/places", sizes.objects))
  val extras: GrowingBuffer[VulkanBuffer[ObjectExtra]] = scope.addOrCloseScope(GrowingBuffer.of("scene/extras", sizes.objects))
  /** as long as the others and written once [[hasLods]] */
  val lods: GrowingBuffer[VulkanBuffer[ObjectLod]] = scope.addOrCloseScope(GrowingBuffer.of("scene/lods", 1))
  private val boundsChanges = scope.addOrCloseScope(RecordChanges(bounds, compiler))
  private val placeChanges = scope.addOrCloseScope(RecordChanges(places, compiler))
  private val extraChanges = scope.addOrCloseScope(RecordChanges(extras, compiler))
  private val lodChanges = scope.addOrCloseScope(RecordChanges(lods, compiler))

  /** of what [[update]] has found moved too, for [[RecordChanges.scatter]] */
  val changes: ArraySeq[RecordChanges[?]] = ArraySeq(boundsChanges, placeChanges, extraChanges, lodChanges)
  val buckets: SceneBuckets = new SceneBuckets
  val moves: NodeMoves = new NodeMoves
  private[scene] val casters = new CasterMotion(this)

  /** a node has had a [[NodeLod]]: few scenes pay for it */
  private[scene] var hasLods = false

  /** all parts that are, in the order in which they have become it */
  private[scene] val blended = new PartList

  private[scene] val mirrors = new java.util.ArrayList[ScenePart]()

  /** those that stand somewhere */
  private[scene] val bent = new java.util.ArrayList[BentMesh]()

  private val versionsBalls = new java.util.ArrayList[VersionsBall]()
  private val ballPlace = FlatArray[Placement](1)

  // by slot
  private var parts = new Array[ScenePart | Null](sizes.objects)
  private var spheres = FlatArray[Pga3dSphere](sizes.objects)
  /** all stands of all nodes that were added or have a group of their own */
  private var treeCount = 0
  /** what was added and not removed, under other nodes too, and whose it is: that model has it among its own */
  private val modelOf = mutable.LinkedHashMap[SceneNode, SceneModel | Null]()

  /** so many slots is made room for by all that has something for each: at least as many as the table has */
  def room: Int = Math.max(slots.end, leastRoom)

  /** for so many objects beside those that are */
  def reserve(more: Int): Unit = {
    val count = Math.addExact(slots.end, more)
    leastRoom = Math.max(leastRoom, count)
    lengthen(count)
    changes.foreach(kind => if (kind.records ne lods) kind.reserve(count))
  }

  def sphere(slot: Int): Pga3dSphere = spheres(slot)

  /** as far as its vertices reach */
  def ballOf(placed: PlacedPart, slot: Int): Pga3dSphere = sphere(slot).expand(buckets.reachOf(placed.bucket))

  /** null if there is nothing */
  def ballOf(node: SceneNode, stand: Int): Pga3dSphere | Null = {
    // what has moved since the last frame, whose records go with the next one
    takeMoves()
    val balls = for (placed <- node.placedAt(stand); slot <- placed.firstSlot until placed.firstSlot + placed.count) yield ballOf(placed, slot)
    if (balls.isEmpty) null
    else {
      val center = balls.map(ball => Pga3dAABB(ball.center, ball.center).expand(ball.r)).reduce(_.union(_)).center
      Pga3dSphere(center, balls.map(ball => (ball.center - center).norm + ball.r).max)
    }
  }

  /** as they were added */
  def roots: ArraySeq[SceneNode] = modelOf.keysIterator.filter(_.parent == null).to(ArraySeq)

  /** whose object it is, null for a hole */
  def partAt(slot: Int): ScenePart | Null = parts(slot)

  /** Objects of one mesh and one bucket get slots in a row, so a command draws many of them.
   *
   * @param at    the model stands at each of them; the array is kept and changed
   * @param under the parent, `at` is one place then */
  def add(model: SceneModel, at: FlatArray[Placement], under: SceneNode | Null = null): SceneNode = {
    val root = SceneNode(model.model.root, at, under)(model.partsOf)
    for (i <- FastRange(at.size)) NodeMoves.requirePlace(root, at(i))
    enter(root, model)
    root
  }

  /** a node of no model */
  def add(name: String, at: Placement, under: SceneNode | Null): SceneNode = {
    val node = SceneNode.empty(name, at, under)
    NodeMoves.requirePlace(node, at)
    enter(node, model = null)
    node
  }

  /** `node` and all below it are not drawn any more, their slots are free */
  def remove(node: SceneNode): Unit = {
    val parent = node.parent
    if (parent != null) parent.detach(node)
    leave(node)
    if (parent != null) relistVersions(parent)
  }

  /** all that stands of a model */
  def removeAll(model: SceneModel): Unit = {
    // some may be below others of them, and have gone with those
    model.nodes.to(ArraySeq).foreach(node => if (node.table != null) remove(node))
  }

  /** what is shown, in which views and by which version, is read anew from `node` and those above it */
  def reclassify(node: SceneNode): Unit = {
    for (part <- node.parts if part.isPlaced) reclassify(part)
    node.children.foreach(reclassify)
  }

  private def reclassify(part: ScenePart): Unit = {
    val before = part.chain
    part.chain = chainOf(part)
    if (part.chain != before) {
      writeBounds(part, first = 0, part.node.objectCount)
      casters.change(part.firstSlot, part.node.objectCount)
    }
  }

  /** what `node` and those above it say of versions is read anew */
  def writeLods(node: SceneNode): Unit = {
    keepVersionsBall(node)
    if (!hasLods) {
      hasLods = true
      eachPart(writeLods)
    }
    for (part <- node.parts if part.isPlaced) {
      writeLods(part)
      casters.change(part.firstSlot, part.node.objectCount)
    }
    node.children.foreach(writeLods)
  }

  /** @return how many parts at `node` and below it have the material
   *  @param material null for all */
  def emit(node: SceneNode, factor: Float, material: SceneMaterial | Null): Int = {
    var found = 0
    for (part <- node.parts if material == null || (part.material eq material)) {
      found += 1
      if (part.emission != factor) {
        part.emission = factor
        if (part.isPlaced) writeExtras(part)
      }
    }
    for (child <- node.children) found += emit(child, factor, material)
    found
  }

  /** @param first of the first stand, -1 for none
   *  @param material null for all that glow */
  def lens(node: SceneNode, first: Int, material: SceneMaterial | Null): SeenArea = {
    var area = SeenArea.none
    for (part <- node.parts if part.glowing != SeenArea.none && (material == null || (part.material eq material))) {
      area += part.glowing
      if (part.lens != first) {
        part.lens = first
        if (part.isPlaced) {
          writeExtras(part)
          reclassify(part)
        }
      }
    }
    area
  }

  /** @return the exclusion group of `node` and all below it at its first stand, the next stands have the next numbers
   *
   * It is one of its own from here on, unless `node` is below another one that has been asked about: a thing is in one group. */
  def separate(node: SceneNode): Int = {
    val known = outermostGroup(node)
    if (known >= 0) return known

    if (node.parent == null) node.group = node.firstTree
    else {
      node.group = treeCount
      treeCount += node.standCount
    }
    writeAllExtras(node)
    node.group
  }

  /** after a [[MaterialTable.change]] that says so */
  def rebucket(material: SceneMaterial): Unit = eachPart { part =>
    if (part.material eq material) {
      leaveBucket(part)
      classify(part)
      enterBucket(part)
      writeBounds(part, first = 0, part.node.objectCount)
      casters.change(part.firstSlot, part.node.objectCount)
    }
  }

  /** the holes of a cut-out are others, its bucket is the same */
  private[scene] def recut(material: SceneMaterial): Unit = {
    if (casters.isTracked) eachPart(part => if (part.material eq material) casters.change(part.firstSlot, part.node.objectCount))
  }

  /** These have other versions now.
   *
   * @param model null if others than one may draw them */
  private[scene] def remesh(meshes: collection.Set[PooledMesh], model: SceneModel | Null): Unit = {
    def remesh(part: ScenePart): Unit = if (part.isPlaced && meshes.contains(part.mesh)) {
      if (part.mesh.colorShift != ObjectExtra.noColors) writeExtras(part)
      if (hasMeshlets) countBatches(part, part.mesh.mostBatches(leastMeshlets))
      casters.change(part.firstSlot, part.node.objectCount)
    }

    def remeshFrom(node: SceneNode): Unit = {
      node.parts.foreach(remesh)
      node.children.foreach(remeshFrom)
    }

    if (casters.isTracked || meshes.exists(mesh => mesh.colorShift != ObjectExtra.noColors || mesh.isCut)) {
      if (model == null) eachPart(remesh) else model.nodes.foreach(remeshFrom)
    }
  }

  /** The records of what has moved become changes, and [[sphere]] is up to date.
   *
   * @param frame grows by one each frame */
  def update(frame: Int = 0): Unit = {
    takeMoves()
    if (casters.isTracked) casters.tell(frame)
  }

  /** After [[update]] of the same frame: things of `meshes` within `metres` of `eye` are drawn in another version than before. */
  private[scene] def changeVersions(meshes: java.util.Set[PooledMesh], eye: Pga3dPoint, metres: Double): Unit = if (casters.isTracked) eachPart { part =>
    if (meshes.contains(part.mesh)) {
      for (i <- FastRange(part.node.objectCount)) {
        val ball = spheres(part.firstSlot + i)
        if (ball.center.distanceTo(eye) - ball.r <= metres) casters.changeVersion(part.firstSlot + i)
      }
    }
  }

  /** what [[update]] does before the tracks of casters are told */
  private[scene] def takeMoves(): Unit = {
    if (!versionsBalls.isEmpty) moves.eachMoved { node =>
      val parent = node.parent
      // one that was removed after its move has no ball above it any more
      val versions = if (parent == null || node.table == null) null else parent.versionsAbove
      if (versions != null) versions.versionsBall.nn.isStale = true
    }
    moves.walk(this)
    for (i <- FastRange(versionsBalls.size)) {
      val ball = versionsBalls.get(i)
      if (ball.isStale && ball.fit(this)) {
        for (stand <- FastRange(ball.node.standCount)) {
          ball.node.writeInWorld(ballPlace, 0, stand)
          put(ball, stand, count = 1, ballPlace)
        }
      }
    }
  }

  /** some of [[changes]] wait for a list */
  def isChanged: Boolean = boundsChanges.size > 0 || placeChanges.size > 0 || extraChanges.size > 0 || lodChanges.size > 0

  override def placed(node: SceneNode, first: Int, count: Int, at: FlatArray[Placement]): Unit = {
    val ball = node.versionsBall
    if (ball != null) put(ball, first, count, at)
    for (k <- FastRange(node.parts.length)) {
      val part = node.parts(k)
      if (part.isPlaced) {
        writePlaces(part, first, count, at)
        moveSpheres(part, first, count, at)
        casters.move(part.firstSlot + first, count)
        writeBounds(part, first, count)
      }
    }
  }

  def memory: ArraySeq[SceneMemory] = ArraySeq(bounds, places, extras).map(_.memory(slots.taken)) :+ lods.memory(if (hasLods) slots.taken else 0)

  override def close(): Unit = scope.close()

  private def enter(root: SceneNode, model: SceneModel | Null): Unit = {
    root.firstTree = treeCount
    val added = new java.util.ArrayList[ScenePart]()
    collect(root, added)
    if (!added.isEmpty) place(added)
    treeCount += root.standCount
    val parent = root.parent
    if (parent != null) {
      parent.attach(root)
      relistVersions(parent)
    }
    modelOf(root) = model
    if (model != null) model.nodes += root
    moves.touch(root)
  }

  private def place(added: java.util.ArrayList[ScenePart]): Unit = {
    var count = 0
    added.forEach { part =>
      classify(part)
      count = Math.addExact(count, part.node.objectCount)
    }
    added.sort((a, b) => Integer.compare(a.chain, b.chain))
    var slot = takeSlots(count)
    added.forEach { part =>
      put(part, slot)
      slot += part.node.objectCount
    }
  }

  private def writePlaces(part: ScenePart, first: Int, count: Int, at: FlatArray[Placement]): Unit = {
    val slot = part.firstSlot + first
    for (i <- FastRange(count)) {
      placeChanges(slot + i) = {
        val place = at(i)
        val pose = place.pose
        ObjectPlace(pose.origin.wholeMetres, part.material.number, pose.origin.insideMetre, place.scale.toFloat, pose.bulk)
      }
    }
  }

  private def moveSpheres(part: ScenePart, first: Int, count: Int, at: FlatArray[Placement]): Unit = {
    val slot = part.firstSlot + first
    val sphere = part.mesh.sphere
    for (i <- FastRange(count)) {
      spheres(slot + i) = at(i).around(sphere)
    }
  }

  private def writeBounds(part: ScenePart, first: Int, count: Int): Unit = {
    val slot = part.firstSlot + first
    for (i <- FastRange(count)) {
      boundsChanges(slot + i) = {
        val sphere = spheres(slot + i)
        ObjectBounds(sphere.center.wholeMetres, sphere.r.toFloat, sphere.center.insideMetre, ObjectBounds.shadowOf(part.chain, casters.isMoving(slot + i)))
      }
    }
  }

  /** of one object that is there */
  private[scene] def writeBounds(slot: Int): Unit = {
    val part = parts(slot).nn
    writeBounds(part, slot - part.firstSlot, count = 1)
  }

  private def writeExtras(part: ScenePart): Unit = {
    val count = part.node.objectCount
    val ofStand = count / part.node.standCount
    val firstGroup = groupOf(part.node)
    for (i <- FastRange(count)) {
      extraChanges(part.firstSlot + i) = {
        val stand = i / ofStand
        ObjectExtra(part.emission, group = firstGroup + stand, lens = if (part.lens < 0) -1 else part.lens + stand, part.mesh.colorShift)
      }
    }
  }

  private def writeLods(part: ScenePart): Unit = {
    val node = part.node
    val count = node.objectCount
    val ofStand = count / node.standCount
    val from = node.nearestAbove(_.lod != null)
    val own = if (from == null) NodeLod.ofScene else from.lod.nn
    val versions = node.versionsAbove
    val firstBall = if (versions == null) -1 else versions.versionsBall.nn.firstSlot
    val number = if (versions == null || (versions eq node)) 0 else node.versionBelow(versions)
    val range = LodRange.of(node)
    lods.reserve(part.firstSlot + count)
    for (i <- FastRange(count)) lodChanges(part.firstSlot + i) = ObjectLod(own, range, ball = if (firstBall < 0) -1 else firstBall + i / ofStand, number)
  }

  /** `node` has another [[NodeLod]] */
  private def keepVersionsBall(node: SceneNode): Unit = {
    val isWanted = node.versionsAbove eq node
    val ball = node.versionsBall
    if (isWanted && ball == null) {
      val made = new VersionsBall(node, takeSlots(node.standCount))
      made.relist()
      node.versionsBall = made
      versionsBalls.add(made)
    } else if (!isWanted && ball != null) forget(ball)
  }

  private def forget(ball: VersionsBall): Unit = {
    ball.node.versionsBall = null
    versionsBalls.remove(ball)
    for (stand <- FastRange(ball.node.standCount)) boundsChanges(ball.firstSlot + stand) = ObjectBounds.none
    slots.give(ball.firstSlot, ball.node.standCount)
  }

  /** others are below `node` than were */
  private def relistVersions(node: SceneNode): Unit = {
    val versions = node.versionsAbove
    if (versions != null) {
      versions.versionsBall.nn.relist()
      if (versions eq node) writeLods(node)
    }
  }

  private def put(ball: VersionsBall, first: Int, count: Int, at: FlatArray[Placement]): Unit = {
    // before that what is below the node is told of too
    if (ball.isFitted) {
      val slot = ball.firstSlot + first
      for (i <- FastRange(count)) spheres(slot + i) = at(i).around(ball.sphere)
      for (i <- FastRange(count)) {
        boundsChanges(slot + i) = {
          val sphere = spheres(slot + i)
          ObjectBounds(sphere.center.wholeMetres, sphere.r.toFloat, sphere.center.insideMetre, chain = 0)
        }
      }
    }
  }

  private def writeAllExtras(node: SceneNode): Unit = {
    for (part <- node.parts if part.isPlaced) writeExtras(part)
    node.children.foreach(writeAllExtras)
  }

  private def groupOf(node: SceneNode): Int = {
    val separate = outermostGroup(node)
    if (separate >= 0) separate else node.root.firstTree
  }

  /** -1 if neither `node` nor any above it has one of its own */
  private def outermostGroup(node: SceneNode): Int = {
    var found = -1
    var above: SceneNode | Null = node
    while (above != null) {
      if (above.group >= 0) found = above.group
      above = above.parent
    }
    found
  }

  private def leave(node: SceneNode): Unit = {
    node.table = null
    val ball = node.versionsBall
    if (ball != null) forget(ball)
    modelOf.remove(node).foreach(model => if (model != null) model.nodes -= node)
    for (part <- node.parts if part.isPlaced) take(part)
    node.children.foreach(leave)
  }

  private def collect(node: SceneNode, to: java.util.ArrayList[ScenePart]): Unit = {
    node.table = this
    for (i <- FastRange(node.parts.length)) to.add(node.parts(i))
    for (i <- FastRange(node.children.length)) collect(node.children(i), to)
  }

  private def classify(part: ScenePart): Unit = {
    part.bucket = buckets.numberOf(DrawBucket.of(part.mesh, part.material), part.material.materialType.reach)
    part.chain = chainOf(part)
  }

  private def chainOf(part: ScenePart): Int = {
    var kinds = ViewKind.all
    var version = -1
    var node: SceneNode | Null = part.node
    while (node != null) {
      if (!node.isShown) return ObjectBounds.none.chain
      kinds &= (if (node.waitsSince < 0) node.seenIn else 0)
      if (version < 0) version = node.fixedVersion
      node = node.parent
    }
    if (part.lens >= 0) kinds &= ~ViewKind.Shadow.bit
    ObjectBounds.chain(if (version < 0) part.mesh.firstVersion else part.mesh.chainOf(version), part.bucket, kinds)
  }

  private def takeSlots(count: Int): Int = {
    val first = slots.take(count)
    try {
      lengthen(first + count)
      first
    } catch {
      case e: Throwable =>
        slots.give(first, count)
        throw e
    }
  }

  private def lengthen(count: Int): Unit = {
    bounds.reserve(count)
    places.reserve(count)
    extras.reserve(count)
    if (count > parts.length) {
      val longer = Math.max(count, parts.length * 2)
      parts = java.util.Arrays.copyOf(parts, longer).nn
      val more = FlatArray[Pga3dSphere](longer)
      System.arraycopy(spheres.array, 0, more.array, 0, spheres.array.length)
      spheres = more
    }
  }

  private def put(part: ScenePart, slot: Int): Unit = {
    val count = part.node.objectCount
    part.firstSlot = slot
    enterBucket(part)
    if (part.mirror != null) mirrors.add(part)
    enterBent(part)
    for (i <- FastRange(count)) parts(slot + i) = part
    writeExtras(part)
    if (hasLods) writeLods(part)
    casters.come(slot, count)
  }

  /** The slots are given out again at once: what the next owner writes into them goes to the GPU after this. */
  private def take(part: ScenePart): Unit = {
    val count = part.node.objectCount
    val first = part.firstSlot
    part.firstSlot = -1
    leaveBucket(part)
    if (part.mirror != null) mirrors.remove(part)
    leaveBent(part)
    for (i <- FastRange(count)) {
      parts(first + i) = null
      boundsChanges(first + i) = ObjectBounds.none
    }
    slots.give(first, count)
    casters.gone(first, count)
  }

  private def enterBent(part: ScenePart): Unit = {
    val mesh = part.mesh.bent
    if (mesh != null) {
      if (mesh.parts.isEmpty) bent.add(mesh)
      mesh.parts.add(part)
    }
  }

  private def leaveBent(part: ScenePart): Unit = {
    val mesh = part.mesh.bent
    if (mesh != null) {
      mesh.parts.remove(part)
      if (mesh.parts.isEmpty) bent.remove(mesh)
    }
  }

  private def enterBucket(part: ScenePart): Unit = {
    buckets.count(part.bucket, part.node.objectCount)
    if (hasMeshlets) countBatches(part, part.mesh.mostBatches(leastMeshlets))
    if (buckets(part.bucket).coverage == MaterialCoverage.Blended) blended.add(part)
  }

  private def leaveBucket(part: ScenePart): Unit = {
    buckets.count(part.bucket, -part.node.objectCount)
    if (hasMeshlets) countBatches(part, 0)
    if (buckets(part.bucket).coverage == MaterialCoverage.Blended) blended.remove(part)
  }

  /** @param ofObject instead of what it was counted with */
  private def countBatches(part: ScenePart, ofObject: Int): Unit = {
    if (part.mostBatches != ofObject) buckets.countBatches(part.bucket, (ofObject - part.mostBatches).toLong * part.node.objectCount)
    part.mostBatches = ofObject
  }

  /** all that is, by slot */
  private[scene] def placedParts: ArraySeq[PlacedPart] = {
    val found = ArraySeq.newBuilder[PlacedPart]
    eachPart(part => found += PlacedPart(part, part.firstSlot, part.node.objectCount, part.chain, part.mesh.streams))
    found.result()
  }

  private def eachPart(body: ScenePart => Unit): Unit = {
    val end = slots.end
    var slot = 0
    while (slot < end) {
      val part = parts(slot)
      if (part == null) slot += 1
      else {
        slot += part.node.objectCount
        body(part)
      }
    }
  }
}
