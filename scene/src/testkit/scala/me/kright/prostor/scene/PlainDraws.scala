package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.model.{Material, Mesh, Model, Placement}
import me.kright.prostor.scene.cull.DrawnObject
import me.kright.prostor.scene.gpu.{ObjectExtra, ObjectPlace, SceneTables}
import me.kright.prostor.scene.pipeline.{MaterialPipelines, SceneBackground}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Draws things with the pipelines of materials, a draw each, over records written for the list: what a scene does without its culling. */
final class PlainDraws(compiler: ShaderCompiler, environment: Environment, types: ArraySeq[MaterialType[?]] = ArraySeq.empty)
                      (using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val tables: SceneTables = scope(new SceneTables(compiler, types = types))
  val pipelines: MaterialPipelines = scope(new MaterialPipelines(compiler, environment.glsl, PlainLighting, types))
  private val background = scope(new SceneBackground(compiler, environment.glsl))
  private val meshes = mutable.HashMap[Mesh, PooledMesh]()
  private val materials = mutable.HashMap[Material, SceneMaterial]()
  // of the list that is recorded
  private var indices: VulkanIndexBuffer | Null = null
  /** by the name of a type */
  private var own = Map.empty[String, GpuUntypedAddress]

  def thing(mesh: Mesh, material: Material, at: Placement = Placement.id, emission: Double = 1, lod: Int = 0): PlainThing = {
    PlainThing(meshes.getOrElseUpdate(mesh, tables.geometry.take(mesh)),
      materials.getOrElseUpdate(material, tables.materials.add(material)), at, emission, lod)
  }

  def things(model: Model, at: Placement = Placement.id): ArraySeq[PlainThing] = {
    val all = ArraySeq.newBuilder[PlainThing]
    model.visit((place, _, part) => all += thing(part.mesh, part.material, at * place))
    all.result()
  }

  def prepare(formats: VulkanTargetFormats): Unit = pipelines.types.foreach(materialType => pipelines.prepare(materialType.name, formats))

  /** depth, colour, the environment, markings by their layers, then what is blended, in the order given */
  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, things: ArraySeq[PlainThing]): Unit = {
    val formats = picture.colorOverDepth.targets
    val (solid, others) = things.zipWithIndex.partition((thing, _) => thing.bucket.coverage.isSolid)
    val (markings, blended) = others.partition((thing, _) => thing.bucket.coverage == MaterialCoverage.Marking)
    draw(list, picture, picture.depthOnly, viewpoint, things) { (render, push) =>
      for ((thing, i) <- solid) draw(render, pipelines.depth(thing.bucket, formats), push, thing, i)
    }
    draw(list, picture, picture.colorOverDepth, viewpoint, things) { (render, push) =>
      for ((thing, i) <- solid) draw(render, pipelines.color(thing.bucket, formats), push, thing, i)
      background.draw(render, push.views, push.sky)
      for ((thing, i) <- markings.sortBy(_._1.bucket.layer) ++ blended) draw(render, pipelines.color(thing.bucket, formats), push, thing, i)
    }
    picture.resolve(list)
  }

  /** `body` in a pass into each group of the viewpoint; the instance `i` is `things(i)` */
  def draw(list: VulkanCommandList, picture: HdrPicture, pass: VulkanRenderPass, viewpoint: Viewpoint, things: ArraySeq[PlainThing])
          (body: (VulkanRenderCommands, ScenePush) => Unit): Unit = {
    tables.update(list)
    val geometry = tables.geometry
    val ofMeshes = geometry.indices.complete(list)
    indices = ofMeshes
    val rows = tables.materials.rows.complete(list).address
    own = tables.materials.parameters.map(table => table.materialType.name -> GpuUntypedAddress(table.values.complete(list).address.bits)).toMap
    val lights = environment.lights
    val common = ScenePush(
      views = GpuAddress(0),
      drawn = list.write(things.size)(i => DrawnObject(i, eighths = 0)),
      places = list.write(things.size) { i =>
        val pose = things(i).at.pose
        ObjectPlace(pose.origin.wholeMetres, things(i).material.number, pose.origin.insideMetre, things(i).at.scale.toFloat, pose.bulk)
      },
      extras = list.write(things.size)(i => ObjectExtra(things(i).emission.toFloat, group = 0, lens = -1, things(i).mesh.colorShift)),
      positions = geometry.positions.complete(list).address,
      surfaces = geometry.surfaces.complete(list).address,
      colors = GpuAddress(ofMeshes.address.bits),
      materials = rows,
      own = GpuUntypedAddress(rows.bits),
      sky = environment.write(list, viewpoint),
      lights = list.write(lights.size)(i => SceneLight(lights(i).towards, Pad(), lights(i).illuminance, Pad())),
      light = GpuUntypedAddress(rows.bits),
      reflections = GpuUntypedAddress(rows.bits),
      lightCount = lights.size,
      samples = picture.samples,
      repeating = device.samplers(VulkanSamplerInfo(anisotropy = 16f)))
    for (group <- viewpoint.groups) {
      val push = common.copy(views = group.write(list, viewpoint.origin, picture))
      list.render(pass, group.x, group.y, group.width, group.height)(render => body(render, push))
    }
  }

  def draw(render: VulkanRenderCommands, pipeline: VulkanPipeline, push: ScenePush, thing: PlainThing, instance: Int): Unit = {
    render.bind(pipeline)
    val ofType = push.copy(own = own.getOrElse(thing.bucket.materialType, push.own))
    render.push(ofType)
    render.indices(indices.nn.whole(thing.bucket.indexType))
    val lod = thing.mesh.mesh.lods(thing.lod)
    render.drawIndexed(lod.indexCount, first = thing.mesh.firstIndex + lod.firstIndex, vertexOffset = thing.mesh.firstVertex, firstInstance = instance)
  }

  override def close(): Unit = scope.close()
}
