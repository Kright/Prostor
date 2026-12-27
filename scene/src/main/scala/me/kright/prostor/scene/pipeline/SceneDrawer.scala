package me.kright.prostor.scene.pipeline

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.GpuView
import me.kright.prostor.scene.{DrawBucket, FrameLight, MaterialCoverage, PlainLighting, SceneDraws, SceneLighting, ScenePush, SceneSelection, given}
import me.kright.prostor.scene.cull.DrawnObject
import me.kright.prostor.scene.question.ViewedDraws
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress}

/** Draws what a [[SceneDraws]] shows, to each display its own list, and asks nothing of the tables: they may be changed meanwhile.
 *
 * @param lighting what the pipelines are compiled with */
private[scene] final class SceneDrawer(pipelines: ScenePipelines, lighting: SceneLighting)(using device: VulkanDevice) {
  private val repeating = device.samplers(VulkanSamplerInfo(anisotropy = 16f))

  /** opaque things first: they hide what costs more */
  def depth(list: VulkanCommandList, draws: SceneDraws, pass: VulkanRenderPass): Unit = eachDisplay(list, draws, pass, PlainLighting) { (render, display) =>
    drawAll(render, draws, display, MaterialCoverage.Opaque, isDepth = true, PlainLighting)
    drawAll(render, draws, display, MaterialCoverage.CutOut, isDepth = true, PlainLighting)
  }

  def color(list: VulkanCommandList, draws: SceneDraws, light: FrameLight): Unit = {
    requireOurs(light)
    eachDisplay(list, draws, draws.picture.colorOverDepth, light) { (render, display) =>
      drawAll(render, draws, display, MaterialCoverage.Opaque, isDepth = false, light)
      drawAll(render, draws, display, MaterialCoverage.CutOut, isDepth = false, light)
      pipelines.background.draw(render, draws.views(display), draws.selection.sky)
      // after the background, which goes wherever there is no depth, and markings leave none
      drawMarkings(render, draws, display, light)
    }
  }

  def blended(list: VulkanCommandList, draws: SceneDraws, light: FrameLight): Unit = {
    requireOurs(light)
    eachDisplay(list, draws, draws.picture.kept, light)((render, display) => drawBlended(render, draws, display, light))
  }

  /** All of a display at once, of the lists that [[color]] and [[blended]] draw.
   *
   * @param light that of the scene where the shaders read it, see [[requireOurs]] */
  def numbers(list: VulkanCommandList, draws: SceneDraws, light: FrameLight, viewed: ViewedDraws): Unit = {
    eachDisplay(list, draws, viewed.pass, light, viewed) { (render, display) =>
      drawAll(render, draws, display, MaterialCoverage.Opaque, isDepth = false, light, viewed)
      drawAll(render, draws, display, MaterialCoverage.CutOut, isDepth = false, light, viewed)
      drawMarkings(render, draws, display, light, viewed)
      drawBlended(render, draws, display, light, viewed)
    }
  }

  /** see [[Scene.bindCasters]] */
  def bindCasters(render: VulkanRenderCommands, seen: SceneSelection, number: Int, formats: VulkanTargetFormats, views: GpuAddress[GpuView],
                  drawn: GpuAddress[DrawnObject]): Unit = {
    bindDepth(render, seen, seen.bucket(number), formats, views, drawn, samples = 1)
  }

  /** for the depth of objects of `bucket`, by commands of one's own */
  def bindDepth(render: VulkanRenderCommands, seen: SceneSelection, bucket: DrawBucket, formats: VulkanTargetFormats, views: GpuAddress[GpuView],
                drawn: GpuAddress[DrawnObject], samples: Int): Unit = {
    bindIndices(render, seen, bucket)
    render.bind(pipelines.materials.depth(bucket, formats))
    push(render, seen, bucket, views, drawn, samples, PlainLighting)
  }

  def requireOurs(light: FrameLight): Unit = {
    if (light.lighting ne lighting) {
      throw new IllegalArgumentException(
        if (lighting eq PlainLighting) "light is given to a scene that was made without a `lighting`"
        else "this scene was made with a `lighting`: `opaque` and `blended` are to be given what that has made for this list")
    }
  }

  private inline def eachDisplay(list: VulkanCommandList, draws: SceneDraws, pass: VulkanRenderPass, light: FrameLight, viewed: ViewedDraws | Null = null)
                                (inline body: (VulkanRenderCommands, Int) => Unit): Unit = {
    val groups = draws.groups
    for (display <- FastRange(groups.length)) {
      val group = groups(display)
      draws.declareReads(list)
      light.declareReads(list)
      if (viewed != null) list.reads(draws.selection.chosen.buffer).reads(draws.selection.buffers.lods)
      list.render(pass, group.x, group.y, group.width, group.height)(render => body(render, display))
    }
  }

  private def drawMarkings(render: VulkanRenderCommands, draws: SceneDraws, display: Int, light: FrameLight, viewed: ViewedDraws | Null = null): Unit = {
    val markings = draws.selection.markings
    for (i <- FastRange(markings.length)) drawBucket(render, draws, display, markings(i), isDepth = false, light, viewed)
  }

  /** objects of equal pipelines that follow one another go by one call */
  private def drawBlended(render: VulkanRenderCommands, draws: SceneDraws, display: Int, light: FrameLight, viewed: ViewedDraws | Null = null): Unit = {
    val blended = draws.blended
    var first = 0
    while (first < blended.size) {
      val number = blended.bucketAt(display, first)
      var end = first + 1
      while (end < blended.size && blended.bucketAt(display, end) == number) end += 1

      val bucket = draws.selection.bucket(number)
      bindIndices(render, draws.selection, bucket)
      val backs = if (draws.selection.isTraced && viewed == null) pipelines.materials.backs(bucket, draws.formats) else null
      if (backs == null) {
        drawBlended(render, draws, display, bucket, colorOf(draws, bucket, isSwitching = false, viewed), first, end - first, light, viewed)
      } else {
        val fronts = pipelines.materials.fronts(bucket, draws.formats)
        FastRange.cfor(first, _ < end, _ + 1) { i =>
          drawBlended(render, draws, display, bucket, backs, i, 1, light, viewed)
          drawBlended(render, draws, display, bucket, fronts, i, 1, light, viewed)
        }
      }
      first = end
    }
  }

  private def colorOf(draws: SceneDraws, bucket: DrawBucket, isSwitching: Boolean, viewed: ViewedDraws | Null): VulkanPipeline = {
    if (viewed == null) pipelines.materials.color(bucket, draws.formats, isSwitching, draws.selection.isTraced)
    else viewed.pipelineOf(bucket, isSwitching)
  }

  private def drawBlended(render: VulkanRenderCommands, draws: SceneDraws, display: Int, bucket: DrawBucket, pipeline: VulkanPipeline, first: Int, count: Int,
                          light: FrameLight, viewed: ViewedDraws | Null): Unit = {
    render.bind(pipeline)
    push(render, draws.selection, bucket, draws.views(display), draws.blended.drawn, draws.samples, light, viewed)
    render.drawIndirect(draws.blended.commandsOf(display, first, count))
  }

  private def drawAll(render: VulkanRenderCommands, draws: SceneDraws, display: Int, coverage: MaterialCoverage, isDepth: Boolean,
                      light: FrameLight, viewed: ViewedDraws | Null = null): Unit = {
    val seen = draws.selection
    FastRange.cfor(1, _ < seen.bucketCount + 1, _ + 1) { number =>
      if (seen.bucket(number).coverage == coverage) drawBucket(render, draws, display, number, isDepth, light, viewed)
    }
  }

  private def drawBucket(render: VulkanRenderCommands, draws: SceneDraws, display: Int, number: Int, isDepth: Boolean, light: FrameLight,
                         viewed: ViewedDraws | Null): Unit = {
    val seen = draws.selection
    if (seen.objectCountOf(number) > 0) {
      val bucket = seen.bucket(number)
      bindIndices(render, seen, bucket)
      drawRow(render, draws, display, number, isSwitching = false, isDepth, light, viewed)
      if (draws.samples > 1 && bucket.coverage.isSolid) drawRow(render, draws, display, number, isSwitching = true, isDepth, light, viewed)
    }
  }

  private def drawRow(render: VulkanRenderCommands, draws: SceneDraws, display: Int, number: Int, isSwitching: Boolean, isDepth: Boolean,
                      light: FrameLight, viewed: ViewedDraws | Null = null): Unit = {
    val bucket = draws.selection.bucket(number)
    render.bind(
      if (isDepth) pipelines.materials.depth(bucket, draws.formats, isSwitching)
      else colorOf(draws, bucket, isSwitching, viewed)
    )
    push(render, draws.selection, bucket, draws.views(display), draws.drawn.buffer.address, draws.samples, light, viewed)
    val list = if (isDepth) draws.depthListOf(display) else display
    render.drawIndirect(draws.commandsOf(list, number, isSwitching), draws.lengthOf(list, number, isSwitching))
  }

  private def bindIndices(render: VulkanRenderCommands, seen: SceneSelection, bucket: DrawBucket): Unit = {
    render.indices(seen.buffers.indices.whole(bucket.indexType))
  }

  private def push(render: VulkanRenderCommands, seen: SceneSelection, bucket: DrawBucket, views: GpuAddress[GpuView], drawn: GpuAddress[DrawnObject],
                   samples: Int, light: FrameLight, viewed: ViewedDraws | Null = null): Unit = {
    val buffers = seen.buffers
    // a push refuses 0
    val unread = GpuUntypedAddress(buffers.materials.address.bits)
    render.push(ScenePush(
      views = views,
      drawn = drawn,
      places = buffers.places.address,
      extras = buffers.extras.address,
      positions = buffers.positions.address,
      surfaces = buffers.surfaces.address,
      colors = buffers.colors,
      materials = buffers.materials.address,
      own = GpuUntypedAddress(buffers.ownOf(bucket.materialType).address.bits),
      sky = seen.sky,
      lights = seen.lights,
      light = if (light eq PlainLighting) unread else light.address,
      reflections = if (viewed != null) viewed.data else if (seen.isTraced) seen.reflections else unread,
      lightCount = seen.lightCount,
      samples = samples,
      repeating = repeating))
  }
}
