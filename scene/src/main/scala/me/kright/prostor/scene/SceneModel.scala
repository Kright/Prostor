package me.kright.prostor.scene

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.model.{LinearColor, Material, Mesh, MeshPart, MeshUse, Model, Node, SeenArea}
import me.kright.prostor.scene.bones.ModelBones
import me.kright.prostor.scene.gpu.{SceneTables, ShownImages}
import me.kright.prostor.vulkan.VulkanTicket

import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** A model whose drawn parts are in the tables of a scene. Meshes and images are shared with other models that hold the same objects.
 * Equal materials of a model have one row, but two models have two: a change of one is not seen on the other.
 *
 * Closed by who has loaded it, on the thread that changes the scene; what stands of it leaves the scene with it. A scene that is closed
 * closes its models too.
 *
 * @param model once this is made its arena may be closed */
final class SceneModel private[scene](val model: Model, private[scene] val tables: SceneTables) extends AutoCloseable {
  private val scope = new CloseableScope
  private val meshes = mutable.LinkedHashMap[Mesh, PooledMesh]()
  private val ofMaterials = mutable.LinkedHashMap[Material, SceneMaterial]()
  /** what is drawn of each node, found once: a program may add the model thousands of times in a frame */
  private val drawn = mutable.HashMap[Node, ArraySeq[(mesh: PooledMesh, material: SceneMaterial, glowing: SeenArea, mirror: MirrorShape | Null)]]()
  /** what was added of it and not removed; belongs to the [[ObjectTable]] */
  private[scene] val nodes = mutable.LinkedHashSet[SceneNode]()
  private[scene] val images = new ShownImages
  /** the last of its uploads: a loader that awaits it before the next model bounds the memory that waits for the GPU */
  val uploaded: VulkanTicket = scope.closeOnFailure(load())
  private var hasClosed = false
  def isClosed: Boolean = hasClosed

  /** null if none of its meshes has any */
  private[scene] val bones: ModelBones | Null = {
    val bent = meshes.valuesIterator.filter(_.mesh.bones != null).to(ArraySeq)
    if (bent.isEmpty) null else new ModelBones(toString, bent)
  }

  /** a pose for [[Scene.bend]] has as many at least; 0 for a model that does not bend */
  def boneCount: Int = if (bones == null) 0 else bones.count

  /** something of it is drawn by pieces, in a scene that has any */
  private[scene] def hasPieces: Boolean = meshes.valuesIterator.exists(_.mostBatches(tables.leastMeshlets) > 0)

  /** what a scene does in another way than the model asks, in words */
  def notes: ArraySeq[String] = materials.flatMap(entry => Option(entry.note))

  /** what of it is drawn */
  def materials: ArraySeq[SceneMaterial] = ofMaterials.valuesIterator.to(ArraySeq)

  def material(name: String): SceneMaterial = {
    val found = materials.filter(_.value.name == name)
    if (found.isEmpty) throw new NoSuchElementException(s"no material of $this is called '$name', there are ${materials.map(_.value.name).mkString(", ")}")
    if (found.size > 1) throw new NoSuchElementException(s"${found.size} materials of $this are called '$name': find yours among `materials`")
    found(0)
  }

  /** what `materialType` has made of the slot of this material */
  def parameters[P](name: String, materialType: MaterialType[P]): SceneParameters[P] = {
    val found = material(name)
    if (found.materialType ne materialType) throw new IllegalArgumentException(s"$found is drawn by the ${found.materialType}, not by the $materialType")
    found.parameters.asInstanceOf[SceneParameters[P]]
  }

  override def toString: String = s"the model '${model.root.name}'"

  override def close(): Unit = {
    if (!isClosed && !tables.isClosed) tables.writer("SceneModel.close") {
      tables.objects.removeAll(this)
      giveBack()
    }
  }

  /** [[close]] on any thread, for one that was never added or changed */
  private[prostor] def discard(): Unit = if (!isClosed && !tables.isClosed) giveBack()

  /** Nothing stands of it. On any thread if it was never added. */
  private[scene] def giveBack(): Unit = {
    hasClosed = true
    scope.close()
  }

  /** Whether other models of the scene draw this image of it, of so many levels, too. Any thread. */
  def isShared(content: String, levelCount: Int): Boolean =
    tables.materials.usersOf(content, levelCount) > materials.map(material => ShownImages.usesOf(material.value, content)).sum

  private[scene] def pooled(mesh: Mesh): PooledMesh =
    meshes.getOrElse(mesh, throw new IllegalArgumentException(s"$mesh is not among the meshes that $this draws"))

  /** what is drawn at `node`, which mirrors `of` */
  private[scene] def partsOf(node: SceneNode, of: Node): ArraySeq[ScenePart] = {
    if (isClosed) throw new IllegalStateException(s"$this is closed")
    drawn(of).map(part => new ScenePart(node, this, part.mesh, part.material, part.glowing, part.mirror))
  }

  private def load(): VulkanTicket = {
    eachDrawn(model.root) { part =>
      meshes.getOrElseUpdate(part.mesh, {
        val mesh = tables.geometry.take(part.mesh)
        scope.onClose(tables.geometry.give(mesh))
        mesh
      })
    }
    var last = VulkanTicket.done
    eachDrawn(model.root) { part =>
      ofMaterials.getOrElseUpdate(part.material, {
        val entry = tables.materials.add(part.material, images)
        scope.onClose(tables.materials.remove(entry))
        last = entry.uploaded
        entry
      })
    }
    findDrawn(model.root, mutable.HashMap())
    last
  }

  private def findDrawn(node: Node, areas: mutable.HashMap[Mesh, SeenArea]): Unit = {
    drawn(node) = node.parts.filter(_.use == MeshUse.Drawn).map { part =>
      val glowing = if (part.material.emission == LinearColor.black) SeenArea.none else areas.getOrElseUpdate(part.mesh, SeenArea.of(part.mesh))
      (mesh = meshes(part.mesh), material = ofMaterials(part.material), glowing = glowing, mirror = MirrorMaterial.shapeOf(part.mesh, part.material))
    }
    node.children.foreach(findDrawn(_, areas))
  }

  private def eachDrawn(node: Node)(body: MeshPart => Unit): Unit = {
    node.parts.foreach(part => if (part.use == MeshUse.Drawn) body(part))
    node.children.foreach(eachDrawn(_)(body))
  }
}


object SceneModel {
  given CanEqual[SceneModel | Null, Null] = CanEqual.derived
}
