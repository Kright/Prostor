package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.view.{Environment, GpuView, HdrPicture, ViewGroup, Viewpoint}
import me.kright.prostor.model.{Material, Mesh, Model, NodePaths, Placement, SeenArea, TexelImage}
import me.kright.prostor.scene.cull.{DisplayCovers, DrawnObject, SceneCuller}
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.scene.pipeline.{DrawKind, SceneDrawer, ScenePipelines, SideBySide}
import me.kright.prostor.scene.question.{SceneExplainer, ScenePicker, SceneQuestion}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuAddress

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Models that stand in a world and are drawn from there. [[load]] and [[prepare]] are for any thread. What changes the scene, [[select]]
 * too, is for one thread at a time. [[prepass]], [[opaque]] and [[blended]] are for whoever records the list, while the scene is changed further.
 *
 * Lists are submitted in the order of their [[select]].
 *
 * @param formats of the picture, `HdrPicture.formats`; null for a program that calls [[prepare]] itself, beside its frames, before the first with a [[prepass]]
 * @param lods    which version of a mesh is shown: [[LodByError]]
 * @param types   of materials, beside [[MaterialType.standard]]
 * @param room    what the buffers begin with, and double when they are full; or [[SceneLimits]] of the memory that geometry and images take, by which no frame makes one longer
 * @param lighting lamps and shadows; [[opaque]] and [[blended]] are given what it has made for their list
 * @param reflections of materials that are traced, others mirror the sky; with one of `prostor-raytracing` a [[SceneSelection]] is told in each frame what to trace
 * @param executor helps the thread that calls [[load]] or [[prepare]] to make pipelines, with four threads or a quarter of the processor at most; by default nobody does
 * @param compiling when shaders are made, and so whether a frame may wait for some
 * @param mirroring what traced materials mirror at first: `Sky` for a program that begins without [[SceneSelection.reflections]]
 * @param hasMeshlets whether the pieces of cut meshes are kept, for [[cullsMeshlets]], and whoever loads for this scene has meshes cut; without them it makes no buffer and no pass, and draws all whole
 * @param leastMeshlets of a version that goes by pieces, coarser ones are drawn whole */
final class Scene(compiler: ShaderCompiler,
                  val environment: Environment,
                  formats: VulkanTargetFormats | Null,
                  lods: LodRule[?],
                  types: ArraySeq[MaterialType[?]] = ArraySeq.empty,
                  room: SceneSizes | SceneLimits = SceneSizes(),
                  lighting: SceneLighting = PlainLighting,
                  reflections: SceneReflections = SkyReflections,
                  executor: Executor = _.run(),
                  compiling: ShaderCompiling = ShaderCompiling.WhenNeeded,
                  mirroring: SceneMirroring = SceneMirroring.World,
                  hasMeshlets: Boolean = false,
                  leastMeshlets: Int = SceneSizes.leastMeshlets)
                 (using device: VulkanDevice) extends AutoCloseable {
  if (!device.has(VulkanFeature.DrawIndirectFirstInstance)) {
    throw new VulkanException(s"$device has no `${VulkanFeature.DrawIndirectFirstInstance.vulkanName}`, and a scene draws by it alone: choose another device")
  }

  private val scope = new CloseableScope
  /** Whether what is behind other things is left out of what the displays draw. The picture is the same to the last bit; it saves what it leaves out and costs
   * a little. */
  @volatile var skipsCovered: Boolean = false
  /** whatever has a [[MirrorMaterial]] */
  val mirrors: SceneMirrors = scope.addOrCloseScope(new SceneMirrors(this, compiler))
  private val allTypes = (types ++ reflections.types) :+ mirrors.materialType
  /** what they change goes round the checks of this class */
  private[prostor] val tables: SceneTables = scope.addOrCloseScope(new SceneTables(compiler, room, allTypes, hasRays = reflections.sendsRays && reflections.isPossible(device),
    hasMeshlets = hasMeshlets, leastMeshlets = leastMeshlets))
  private[scene] val pipelines = scope.addOrCloseScope(new ScenePipelines(compiler, environment.glsl, lighting,
    if (reflections.isPossible(device)) reflections else SkyReflections, allTypes, SideBySide.of(executor), compiling, mirroring))
  private[scene] val culler = scope.addOrCloseScope(new SceneCuller(tables, lods, compiler))
  private val drawer = new SceneDrawer(pipelines, lighting)
  /** Whether pieces of cut meshes that a view does not see are left out of what it draws, displays and mirrors alike: from the next [[select]] on. The picture is the same to the
   * last bit. True at first in a scene that has any, and nothing without them. */
  def cullsMeshlets: Boolean = culler.cullsMeshlets

  def cullsMeshlets_=(value: Boolean): Unit = culler.cullsMeshlets = value

  /** numbers in place of light */
  val views: SceneViews = scope.addOrCloseScope(new SceneViews(compiler, pipelines, drawer, lighting, reflections))
  private val picker = scope.addOrCloseScope(new ScenePicker(tables, culler, drawer, pipelines.materials))
  private val covers = scope.addOrCloseScope(new DisplayCovers)
  private val writer = tables.writer
  if (formats != null) scope.closeOnFailure(prepare(formats))

  /** Before the first frame that draws into pictures of other formats, on any thread. It takes a part of a second.
   *
   * @param formats without colours for maps of shadows: [[casters]] */
  def prepare(formats: VulkanTargetFormats): Unit = {
    pipelines.prepare(formats)
    if (compiling == ShaderCompiling.Beforehand) culler.prepareMeshlets()
  }

  /** Makes the shaders of traced materials that mirror this, as [[prepare]] of other formats, on any thread. What is there takes no time. */
  def prepare(mirroring: SceneMirroring): Unit = {
    val _ = pipelines.prepare(mirroring)
  }

  /** whether [[prepare]] of it is over */
  def isPrepared(mirroring: SceneMirroring): Boolean = pipelines.isReady(mirroring)

  /** Makes the shaders of materials to come, as [[load]] of a model with them does, on any thread. A [[change]] into one like these, whatever its numbers and maps, then waits for nothing. */
  def prepare(materials: ArraySeq[Material]): Unit = {
    val _ = pipelines.prepare(materials.map(material => DrawKind.of(tables.materials.typeOf(material.slot), material)))
  }

  /** programs of shaders that [[load]], [[prepare]] and others are making now, on whatever thread, or are about to */
  def shadersInWork: Int = pipelines.inWork

  /** The last time that a frame waited for shaders, of a [[change]] or of a list, null for never: for who hunts for a stall. */
  def shaderHalt: ShaderHalt | Null = pipelines.lastHalt

  /** Copies the geometry and the textures and makes the pipelines, on any thread; the arena of the model may be closed after it. Whoever
   * loads a model closes it.
   *
   * @param model prepared by prostor-import
   * @throws SceneLimitException for the first mesh or image of it that does not fit; what came before goes back */
  def load(model: Model): SceneModel = {
    val loaded = tables.load(model)
    try {
      pipelines.prepare(loaded.materials.map(material => DrawKind.of(material.materialType, material.value)))
      if (loaded.hasPieces) culler.prepareMeshlets()
    } catch {
      case e: Throwable =>
        loaded.giveBack()
        throw e
    }
    loaded
  }

  def add(model: SceneModel, pose: Pga3dMotor): SceneNode = add(model, Placement(pose))

  def add(model: SceneModel, place: Placement): SceneNode = add(model, FlatArray.from(ArraySeq(place)))

  /** A forest: many times one model, for a part of the price of as many calls.
   *
   * @param places belong to the scene from here on: [[move]] changes them */
  def add(model: SceneModel, places: FlatArray[Placement]): SceneNode = writer("add") {
    requireLoadedHere(model)
    tables.objects.add(model, places)
  }

  /** Room for so many objects beside those that are, before a forest comes piece by piece: else the tables double as they fill, each time in a frame of 2 to 9 ms.
   * [[SceneLimits]] do it at the start. */
  def reserve(objects: Int): Unit = writer("reserve") {
    if (objects < 0) throw new IllegalArgumentException(s"room for $objects objects")
    tables.objects.reserve(objects)
  }

  /** What moves with another node: a lamp on a car, a wheel that was not in its model.
   *
   * @param place relative to `under` */
  def add(model: SceneModel, place: Placement, under: SceneNode): SceneNode = change("add", under) {
    requireLoadedHere(model)
    tables.objects.add(model, FlatArray.from(ArraySeq(place)), under)
  }

  private[prostor] def ready: ReadyVersions | Null = culler.ready

  private[prostor] def ready_=(value: ReadyVersions | Null): Unit = culler.ready = value

  /** [[add]] of what no view shows until [[letStand]] says that it stands. */
  private[prostor] def addWaiting(model: SceneModel, place: Placement, under: SceneNode): SceneNode = change("add", under) {
    val node = add(model, place, under)
    val ready = culler.ready
    if (ready != null) {
      node.waitsSince = ready.time
      tables.objects.reclassify(node)
    }
    node
  }

  /** Asked once a frame of what [[addWaiting]] gave: whether it is seen from the next [[select]] on. It is where nothing has to be made of its versions, or all is, and where no frame
   * was drawn since the last question: nobody would ever ask for them. */
  private[prostor] def letStand(node: SceneNode): Boolean = change("letStand", node) {
    val ready = culler.ready
    if (node.waitsSince >= 0) {
      if (ready == null || node.waitedAt == ready.time || ready.isReady(node, since = node.waitsSince)) {
        node.waitsSince = -1
        tables.objects.reclassify(node)
      } else node.waitedAt = ready.time
    }
    node.waitsSince < 0
  }

  /** A node without a model: a place for one that is still loaded, or for a camera on a car, see [[SceneNode.inWorld]].
   *
   * @param under null for the world */
  def add(place: Placement, name: String = "node", under: SceneNode | Null = null): SceneNode = writer("add") {
    if (under != null) requireHere(under)
    tables.objects.add(name, place, under)
  }

  /** A mesh whose vertices the program writes: into the streams of what it gets, then [[update]].
   *
   * @param mesh  its first version is where they begin; its arena may be closed after this
   * @param under the parent, null for the world */
  def live(mesh: Mesh, material: Material, place: Placement, under: SceneNode | Null = null): LiveMesh = writer("live") {
    if (under != null) requireHere(under)
    val scope = new CloseableScope
    scope.closeOnFailure {
      val copy = LiveMesh.copyOf(mesh)(using Arena.ofAuto().nn)
      val made = new LiveMesh(tables.objects.add(scope(load(Model(copy, material))), FlatArray.from(ArraySeq(place)), under), tables, scope)
      tables.live.add(made)
      made
    }
  }

  def live(mesh: Mesh, material: Material, pose: Pga3dMotor): LiveMesh = live(mesh, material, Placement(pose))

  /** What the program has written into the streams is seen from the next [[select]] on. The bounds are found anew. */
  def update(mesh: LiveMesh): Unit = change("update", mesh.node) {
    mesh.update()
    tables.objects.moves.touch(mesh.node)
  }

  /** The pose of a model whose meshes have bones, seen from the next [[select]] on wherever it stands: they are bent on the GPU. A mesh whose own bones stand as they did is left alone.
   *
   * @param bones where each takes what lies in a mesh, in the space of the node that has it; copied. Before the first call all are `Placement.id` */
  def bend(model: SceneModel, bones: FlatArray[Placement]): Unit = writer("bend") {
    requireLoadedHere(model)
    if (model.isClosed) throw new IllegalStateException(s"$model is closed")
    val own = model.bones
    if (own == null) throw new IllegalArgumentException(s"no mesh of $model has bones: `mesh.onBones` gives them")
    own.bend(bones)
    for (i <- FastRange(own.meshes.length)) {
      val mesh = own.meshes(i)
      if (mesh.isMoved) {
        tables.geometry.measure(mesh.pooled)
        for (k <- FastRange(mesh.parts.size)) tables.objects.moves.touch(mesh.parts.get(k).node)
      }
    }
  }

  /** A node and all below it, relative to its parent, as in the model. The scale stays. */
  def move(node: SceneNode, pose: Pga3dMotor): Unit = change("move", node)(tables.objects.moves.move(node, pose))

  def move(node: SceneNode, place: Placement): Unit = change("move", node)(tables.objects.moves.move(node, place))

  /** @param stand which of the places that the root was added at */
  def move(root: SceneNode, stand: Int, pose: Pga3dMotor): Unit = change("move", root)(tables.objects.moves.move(root, stand, pose))

  def move(root: SceneNode, stand: Int, place: Placement): Unit = change("move", root)(tables.objects.moves.move(root, stand, place))

  /** A node and all below it; again does nothing. */
  def remove(node: SceneNode): Unit = writer("remove") {
    if (node.table != null) {
      requireHere(node)
      tables.objects.remove(node)
    }
  }

  /** What is below a hidden node is hidden too. */
  def show(node: SceneNode, isShown: Boolean = true): Unit = change("show", node) {
    node.isShown = isShown
    tables.objects.reclassify(node)
  }

  /** A factor on what a node and all below it emit: a lamp that is switched on and off.
   *
   * @param material of these alone; null for all */
  def emit(node: SceneNode, factor: Double, material: SceneMaterial | Null = null): Unit = change("emit", node) {
    if (!(factor >= 0 && factor <= Float.MaxValue)) throw new IllegalArgumentException(s"$node is to emit $factor times what its materials do")
    val found = tables.objects.emit(node, factor.toFloat, material)
    if (found == 0) throw new IllegalArgumentException(s"nothing at $node and below it ${if (material == null) "is drawn" else s"has the $material"}")
  }

  /** The meshes of this very node that emit are the lens of a lamp: they glow as much as it shines towards the eye, a texture of the emission
   * and [[emit]] being factors on it, and cast no shadow.
   *
   * @param lamp     its number among those of the [[FrameLight]]; the next places that the root was added at have the next ones. Null: a lens no more
   * @param material of the lens, when others of the node emit too; null for all
   * @return the size of the lens where the node is not scaled */
  def lens(node: SceneNode, lamp: Int | Null, material: SceneMaterial | Null = null): SeenArea = change("lens", node) {
    val first = if (lamp == null) -1 else lamp
    if (lamp != null && first < 0) throw new IllegalArgumentException(s"$node is to be the lens of the lamp $first, they count from 0")
    if (lighting eq PlainLighting) throw new IllegalArgumentException(s"$node is to be the lens of a lamp, but the scene was made without a `lighting`")
    if (node.copies != null) throw new IllegalArgumentException(s"$node is to be the lens of one lamp, but its parts are repeated at ${node.copies.size} places")
    val area = tables.objects.lens(node, first, material)
    if (area == SeenArea.none) throw new IllegalArgumentException(s"$node is to be a lens, but ${if (material == null) "nothing of it" else s"no $material of it"} emits")
    area
  }

  /** The views that show a node and all below it; those above it may allow fewer. None hide it. */
  def seenIn(node: SceneNode, kinds: ViewKind*): Unit = change("seenIn", node) {
    node.seenIn = kinds.foldLeft(0)(_ | _.bit)
    tables.objects.reclassify(node)
  }

  private[scene] def aimMirrors(node: SceneNode, aim: MirrorAim | Null): Unit = change("mirrors.turn", node) {
    if (!node.hasMirrors) throw new IllegalArgumentException(s"no mirror is at $node or below it: a mirror is what has a MirrorMaterial")
    node.mirrorAim = aim
  }

  /** One version of the meshes of a node and all below it, whatever the distance, the last one of a mesh that has fewer.
   *
   * @param version null to choose by the distance again, or as a node above says */
  def fixVersion(node: SceneNode, version: Int | Null): Unit = change("fixVersion", node) {
    val fixed = if (version == null) -1 else version
    if (version != null && fixed < 0) throw new IllegalArgumentException(s"$node is to show the version $fixed: the finest is 0")
    node.fixedVersion = fixed
    tables.objects.reclassify(node)
  }

  /** Other numbers for the choice of versions at a node and all below it: more or less detail, a distance at which it begins or ends, whether its children are versions of one thing. Of the nodes above a thing the
   * nearest that has some holds, with all of them; below a node of versions what is said is within the distances of the version, and such nodes are not one below another.
   *
   * @param own null for those of the node above, or of the scene */
  def lod(node: SceneNode, own: NodeLod | Null): Unit = change("lod", node) {
    if (own != null && own.childrenAreVersions) requireVersionsAt(node)
    if (node.lod != own) {
      node.lod = own
      tables.objects.writeLods(node)
    }
  }

  private def requireVersionsAt(node: SceneNode): Unit = {
    def requireNone(other: SceneNode): Unit = {
      if ((other ne node) && other.versionsBall != null) {
        throw new IllegalArgumentException(s"the children of $node are to be versions, and so are those of $other: one distance chooses among them")
      }
    }

    def requireNoneBelow(other: SceneNode): Unit = {
      requireNone(other)
      other.children.foreach(requireNoneBelow)
    }

    val above = node.versionsAbove
    if (above != null) requireNone(above)
    requireNoneBelow(node)
    if (node.copies != null) throw new IllegalArgumentException(s"the children of $node are to be versions, but its parts are repeated at ${node.copies.size} places")
  }

  /** All that has this material in its model. A frame may do it to any material. Where its type is glass, a cut-out, a marking or thin for the first time, and shaders are made
   * [[ShaderCompiling.WhenNeeded]], it waits for those: [[shaderHalt]]. */
  def change(material: SceneMaterial, to: Material): Unit = writer("change") {
    if (material.table ne tables.materials) throw new IllegalArgumentException(s"$material is loaded by another scene")
    val before = material.value
    val isOther = DrawBucket.isOther(before, to)
    if (isOther) pipelines.halting(s"`Scene.change` of ${material}")(pipelines.prepare(ArraySeq(DrawKind.of(material.materialType, to))))
    tables.materials.change(material, to)
    if (isOther) tables.objects.rebucket(material)
    else if (!MaterialCoverage.areHolesEqual(before, to)) tables.objects.recut(material)
  }

  /** Copies other versions of meshes and other levels of images of a loaded model, finer or coarser, on any thread. They lie beside those that are drawn until [[change]].
   *
   * @param meshes each `of` those the model was loaded with, `now` with all versions or the coarse ones alone, see [[Mesh.missing]]
   * @param images known by their content; a map of a slot of one's own keeps the image it has
   * @throws SceneLimitException for what does not fit beside all else; nothing is changed then */
  def loadLevels(model: SceneModel, meshes: ArraySeq[(of: Mesh, now: Mesh)], images: ArraySeq[TexelImage]): SceneLevels = {
    requireLoadedHere(model)
    val levels = new SceneLevels(model, meshes, images)
    if (levels.hasPieces) levels.closeOnFailure(culler.prepareMeshlets())
    levels
  }

  /** whether some model has this image, of so many levels: another one takes no memory for it then */
  def hasImage(content: String, levelCount: Int): Boolean = tables.materials.usersOf(content, levelCount) > 0

  /** Displays, mirrors, shadows and rays draw these from the next [[select]] on. Nodes, objects and materials of the model stay what they are; a mesh that another model
   * shares changes there too. Nothing if the model is closed by now. */
  def change(levels: SceneLevels): Unit = writer("change") {
    requireLoadedHere(levels.model)
    levels.show()
  }

  /** [[SceneModel.parameters]], every frame if need be */
  def change[P](parameters: SceneParameters[P], to: P): Unit = writer("change") {
    if (parameters.table.materials ne tables.materials) throw new IllegalArgumentException(s"the parameters of the material '${parameters.material}' are loaded by another scene")
    parameters.table.change(parameters, to)
  }

  /** The number by which a map of shadows leaves out a node and all below it. A thing is in one group, that of the outermost node asked
   * about: ask in each frame.
   *
   * @param stand which of the places that the root was added at */
  def groupOf(node: SceneNode, stand: Int = 0): Int = change("groupOf", node) {
    if (stand < 0 || stand >= node.standCount) throw new IllegalArgumentException(s"$node stands at ${node.standCount} places and is asked about the place $stand, they count from 0")
    tables.objects.separate(node) + stand
  }

  /** From here on it is known which things move and what of them changes: for one who keeps maps of shadows. It costs nothing while nobody
   * asks. Closed on this thread, before the scene. */
  def trackCasters(): CasterTrack = writer("trackCasters")(tables.objects.casters.add())

  /** After so many frames without a move a thing is among those that stand still. Each way from one to the other draws a piece of the maps
   * of what is still, so what goes by fits and starts must not change too often. A frame is a list with a [[select]], however many
   * viewpoints it has. */
  def framesToRest: Int = tables.objects.casters.framesToRest

  def framesToRest_=(frames: Int): Unit = writer("framesToRest") {
    if (frames < 1) throw new IllegalArgumentException(s"a thing rests after $frames frames without a move: at least 1")
    tables.objects.casters.framesToRest = frames
  }

  /** What was added to the world, in this order, and not removed. */
  def roots: ArraySeq[SceneNode] = writer("roots")(tables.objects.roots)

  /** @param path of a node in any of [[roots]], as for [[SceneNode.node]] */
  def node(path: String): SceneNode = NodePaths.findAmong(roots, path)(_.name)(_.children)

  /** Sends what has changed to the GPU, and chooses the versions of all objects, once for all displays. */
  def select(list: VulkanCommandList, viewpoint: Viewpoint): SceneSelection = writer("select") {
    val seen = culler.select(list, viewpoint)
    seen.light(list, environment)
    seen
  }

  /** Culls for each display and draws the depth of what is not blended.
   *
   * @param picture its exposure is set already */
  def prepass(list: VulkanCommandList, seen: SceneSelection, picture: HdrPicture): SceneDraws = {
    val groups = seen.viewpoint.groups
    if (!skipsCovered) covers.close()
    if (skipsCovered && canSkipCovered(picture) && seen.objectCount > 0 && SceneCuller.hasRoomForParts(seen.objectCount, groups.length)) {
      prepassInParts(list, seen, picture, groups)
    } else prepass(list, seen, picture, groups, ViewKind.Display)
  }

  /** The same for other eyes, those of a mirror: they see the versions that the displays see. */
  def prepass(list: VulkanCommandList, seen: SceneSelection, picture: HdrPicture, groups: ArraySeq[ViewGroup], kind: ViewKind): SceneDraws = {
    requirePipelines(seen, picture)
    val draws = culler.cull(list, seen, CullView.of(groups, seen.viewpoint.origin, kind), picture.samples, groups)
    culler.drawInto(list, draws, picture, groups)
    drawer.depth(list, draws, picture.depthOnly)
    draws
  }

  /** Whether [[prepass]] can find what is behind other things: with several samples a pixel the device has to have [[VulkanFeature.DepthResolveMinMax]]. */
  def canSkipCovered(picture: HdrPicture): Boolean = picture.isFarthestResolved

  /** What traced things mirror is known now, and may be the other than so far. */
  private def requirePipelines(seen: SceneSelection, picture: HdrPicture): Unit = {
    pipelines.requirePrepared(picture.colorOverDepth.targets)
    val mirroring = if (seen.isTraced) SceneMirroring.World else SceneMirroring.Sky
    if (seen.objectCount > 0 && !pipelines.isReady(mirroring)) pipelines.halting(s"a list whose traced materials mirror the ${mirroring.toString.toLowerCase}")(pipelines.prepare(mirroring))
  }

  private def prepassInParts(list: VulkanCommandList, seen: SceneSelection, picture: HdrPicture, groups: ArraySeq[ViewGroup]): SceneDraws = {
    requirePipelines(seen, picture)
    val views = CullView.of(groups, seen.viewpoint.origin, ViewKind.Display)
    val cover = covers.take(picture, groups)
    val draws = culler.cullShown(list, seen, views, picture.samples, cover, groups)
    draws.drawInto(list, picture, groups)
    drawer.depth(list, draws, picture.depthOnlyResolved)
    culler.cullUncovered(list, draws, views, cover)
    culler.blend(list, draws)
    drawer.depth(list, draws, picture.depthKept)
    draws
  }

  /** The light of all that [[prepass]] has drawn, and the environment where nothing stands. */
  def opaque(list: VulkanCommandList, draws: SceneDraws, light: FrameLight = PlainLighting): Unit = {
    draws.requireOf(list)
    light.requireFor(draws.selection.viewpoint)
    drawer.color(list, draws, light)
  }

  /** Glass and all else that is blended, over what [[opaque]] and passes of the program have drawn, from the farthest to the nearest. Without
   * such things it does nothing. */
  def blended(list: VulkanCommandList, draws: SceneDraws, light: FrameLight = PlainLighting): Unit = {
    draws.requireOf(list)
    light.requireFor(draws.selection.viewpoint)
    if (draws.blended.size > 0) drawer.blended(list, draws, light)
  }

  /** Binds all that `render.drawIndirect` needs to draw the depth of one bucket of `seen` into a map of shadows, by commands of one's own;
   * [[declareCasters]] goes before the bracket. Buckets whose coverage is not `isSolid`
   * have none: glass, markings.
   *
   * @param formats [[prepare]]d
   * @param views   `views.at[0]` is the map
   * @param drawn   where `gl_InstanceIndex` of the commands counts from */
  def bindCasters(render: VulkanRenderCommands, seen: SceneSelection, bucket: Int, formats: VulkanTargetFormats, views: GpuAddress[GpuView],
                  drawn: GpuAddress[DrawnObject]): Unit = {
    drawer.bindCasters(render, seen, bucket, formats, views, drawn)
  }

  /** The next bracket of `list` draws after [[bindCasters]] of `seen`. */
  def declareCasters(list: VulkanCommandList, seen: SceneSelection): Unit = seen.buffers.declareReads(list)

  /** What `viewpoint` is shown of the scene as it is now: objects, versions, triangles, draws, and why the rest is not drawn. What is behind other things is told as
   * the last frame of the same eyes has found it. It costs a list of the GPU, and the
   * frames nothing. Between two frames, on the thread that submits.
   *
   * @param picture  that frames are drawn into: the scene is [[prepare]]d for it
   * @param displays what each group of `viewpoint` is called in the answer */
  def count(viewpoint: Viewpoint, picture: HdrPicture, displays: ArraySeq[SeenDisplay]): SceneCounting = writer("count") {
    ask("scene/count", viewpoint, picture, displays)(new SceneCounting(_, tables.objects.buckets(_)))
  }

  def count(viewpoint: Viewpoint, picture: HdrPicture): SceneCounting = count(viewpoint, picture, SeenDisplay.of(viewpoint))

  /** Why `node` and all below it are seen by `viewpoint` or not, in the scene as it is now. As [[count]], but it waits for the GPU, which looks too whether they
   * are behind other things of the scene, in a depth of its own as large as `picture`.
   *
   * @param node  one that is removed is answered for too
   * @param stand which of the places that its root was added at */
  def explain(viewpoint: Viewpoint, picture: HdrPicture, node: SceneNode, stand: Int, displays: ArraySeq[SeenDisplay]): SceneExplanation = writer("explain") {
    if (stand < 0 || stand >= node.standCount) throw new IllegalArgumentException(s"$node stands at ${node.standCount} places and is asked about the place $stand, they count from 0")
    val table = node.table
    if (table == null) SceneExplanation.without(node, NodeStanding.Removed)
    else if (table ne tables.objects) SceneExplanation.without(node, NodeStanding.InAnotherScene)
    else {
      pipelines.requirePrepared(picture.colorOverDepth.targets)
      val explainer = ask("scene/explain", viewpoint, picture, displays) { question =>
        new SceneExplainer(question, node, stand, tables.objects, culler, drawer, hasLighting = !(lighting eq PlainLighting))
      }
      Using.resource(explainer)(_.await())
    }
  }

  def explain(viewpoint: Viewpoint, picture: HdrPicture, node: SceneNode, stand: Int = 0): SceneExplanation =
    explain(viewpoint, picture, node, stand, SeenDisplay.of(viewpoint))

  /** What `viewpoint` sees in a pixel of its groups and up to 4 pixels beside it, in the scene as it is now, and what stands behind that. As [[count]], a list of the GPU, and the
   * frames do not know of it.
   *
   * @param without they and all below them, at all their places, are looked through */
  def pick(viewpoint: Viewpoint, x: Int, y: Int, without: ArraySeq[SceneNode] = ArraySeq.empty): ScenePick = writer("pick") {
    without.foreach(requireHere)
    picker.pick(viewpoint, x, y, without)
  }

  /** Makes what [[pick]] draws by, for all types of materials there are and those that come later: on any thread, a tenth of a second. Without it the first pick does. */
  def preparePicks(): Unit = pipelines.preparePicks()

  /** A ball around all that is drawn at `node` and below it, hidden or not, in the world as it is now: to look at the whole of it. Null if there is nothing.
   *
   * @param stand which of the places that its root was added at */
  def ballOf(node: SceneNode, stand: Int = 0): Pga3dSphere | Null = writer("ballOf") {
    requireHere(node)
    require(stand >= 0 && stand < node.standCount, s"$node stands at ${node.standCount} places and is asked about the place $stand, they count from 0")
    tables.objects.ballOf(node, stand)
  }

  /** What meshes take, what is free, and whether one more would fit. Any thread. */
  def geometry: GeometryPool = tables.geometry

  /** the same of images */
  def images: ImageBudget = tables.materials.budget

  /** null if it was made without */
  def limits: SceneLimits | Null = tables.limits

  /** Of those that [[SceneLimits]] have room for, which are doubled past it; with what the frames on their way still read. Any thread. */
  def objectsTaken: Int = tables.objects.slots.taken

  /** the same of materials */
  def materialsTaken: Int = tables.materials.numbers.taken

  /** by buffers and textures */
  def memory: ArraySeq[SceneMemory] = tables.memory

  override def close(): Unit = scope.close()

  /** @param answerBy may record more; what it makes closes the question */
  private def ask[T](label: String, viewpoint: Viewpoint, picture: HdrPicture, displays: ArraySeq[SeenDisplay])(answerBy: SceneQuestion => T): T = {
    val scope = new CloseableScope
    scope.closeOnFailure {
      var answer: Option[T] = None
      device.queue.run(label) { list =>
        answer = Some(answerBy(scope(new SceneQuestion(list, culler, tables.objects, mirrors, viewpoint, picture, displays, covers.ofFrame(picture, viewpoint.groups)))))
      }
      answer.get
    }
  }

  private inline def change[T](what: String, node: SceneNode)(inline body: T): T = writer(what) {
    requireHere(node)
    body
  }

  private def requireLoadedHere(model: SceneModel): Unit = {
    if (model.tables ne tables) throw new IllegalArgumentException(s"$model is loaded by another scene: `load` it by this one too")
  }

  private def requireHere(node: SceneNode): Unit = {
    val table = node.table
    if (table == null) throw new IllegalStateException(s"$node is not in the scene any more: it is removed, or its model is closed")
    if (table ne tables.objects) throw new IllegalArgumentException(s"$node stands in another scene")
  }
}
