package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.scene.cull.{DrawnObject, SceneBuckets, SceneCuller}
import me.kright.prostor.scene.pipeline.ScenePipelines
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress, Pad}
import org.lwjgl.vulkan.VK10.{VK_PIPELINE_BIND_POINT_GRAPHICS, vkCmdBindPipeline}

import scala.collection.immutable.ArraySeq

/** The way B for one frame that is drawn again and again: a list for each mask of a bucket, made here on the CPU of what the GPU has culled
 * for the way A. What B would take to cull is not in it. */
final class MaskedDraws(pipelines: ScenePipelines, buckets: SceneBuckets, culled: Culled, formats: VulkanTargetFormats)
                       (using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val samples = formats.samples
  private val hasCount = device.has(VulkanFeature.DrawIndirectCount)

  // the objects of each command, by their shares, so that one command for each is enough
  private val byShare = for {
    row <- culled.rows if row.isSwitching && row.length > 0
    Seq(finer, coarser) <- row.shown(hasCount).grouped(2).toSeq
    (eighths, objects) <- culled.drawn.slice(finer.firstInstance, finer.firstInstance + finer.instanceCount).groupBy(of => DrawnObject.eighths.of(of.bits)).toSeq
  } yield (bucket = row.bucket, eighths = eighths, finer = finer, coarser = coarser, objects = objects)

  private val drawn = scope(new VulkanBuffer[DrawnObject]("masked/drawn", Math.max(byShare.map(_.objects.size).sum, 1)))
  private val firsts = byShare.scanLeft(0)(_ + _.objects.size)

  private val rows = for {
    bucket <- byShare.map(_.bucket).distinct
    ofFiner <- 1 until samples
    isCoarser <- ArraySeq(false, true)
  } yield {
    val commands = byShare.zip(firsts).collect {
      case (part, first) if part.bucket == bucket && samples - part.eighths * samples / 8 == ofFiner =>
        (if (isCoarser) part.coarser else part.finer).copy(instanceCount = part.objects.size, firstInstance = first)
    }
    val buffer = scope(new VulkanBuffer[DrawIndexed]("masked/commands", Math.max(commands.size, 1)))
    val length = scope(new VulkanBuffer[Int]("masked/length", 1))
    if (commands.nonEmpty) device.uploads.write(buffer.all)(i => commands(i))
    device.uploads.write(length.all)(_ => commands.size)
    val mask = if (isCoarser) (1 << samples) - (1 << ofFiner) else (1 << ofFiner) - 1
    val of = buckets(bucket)
    (number = bucket, commands = buffer, length = length,
      depth = scope(new MaskedPipeline(pipelines.materials.depth(of, formats), mask)),
      color = scope(new MaskedPipeline(pipelines.materials.color(of, formats), mask)))
  }

  locally {
    val objects = byShare.flatMap(_.objects)
    if (objects.nonEmpty) device.uploads.write(drawn.all)(i => objects(i))
    device.queue.flush().await()
  }

  val commandCount: Int = byShare.size * 2

  /** what [[SceneDrawer]] does, with these lists in place of the switching ones */
  def draw(list: VulkanCommandList, seen: SceneSelection, culler: SceneCuller, picture: HdrPicture): Unit = {
    val draws = culler.cull(list, seen, CullView.ofDisplays(seen.viewpoint), samples)
    culler.drawInto(list, draws, picture, seen.viewpoint.groups)
    for (pass <- ArraySeq(picture.depthOnly, picture.colorOverDepth)) {
      val isDepth = pass eq picture.depthOnly
      draws.declareReads(list)
      list.reads(drawn)
      rows.foreach(row => list.reads(row.commands).reads(row.length))
      list.render(pass) { render =>
        for (coverage <- ArraySeq(MaterialCoverage.Opaque, MaterialCoverage.CutOut); number <- 1 to seen.bucketCount if seen.bucket(number).coverage == coverage) {
          val bucket = seen.bucket(number)
          render.bind(if (isDepth) pipelines.materials.depth(bucket, formats) else pipelines.materials.color(bucket, formats))
          render.indices(seen.buffers.indices.whole(bucket.indexType))
          push(render, seen, draws, bucket, draws.drawn.buffer.address)
          render.drawIndirect(draws.commandsOf(0, number, isSwitching = false), draws.lengthOf(0, number, isSwitching = false))
          push(render, seen, draws, bucket, drawn.address)
          for (row <- rows if row.number == number) {
            vkCmdBindPipeline(render.vk, VK_PIPELINE_BIND_POINT_GRAPHICS, (if (isDepth) row.depth else row.color).handle)
            render.drawIndirect(row.commands.all, row.length.all)
          }
        }
        if (!isDepth) pipelines.background.draw(render, draws.views(0), seen.sky)
      }
    }
  }

  private def push(render: VulkanRenderCommands, seen: SceneSelection, draws: SceneDraws, bucket: DrawBucket, objects: GpuAddress[DrawnObject]): Unit = {
    val buffers = seen.buffers
    render.push(ScenePush(draws.views(0), objects, buffers.places.address, buffers.extras.address, buffers.positions.address,
      buffers.surfaces.address, buffers.colors, buffers.materials.address, GpuUntypedAddress(buffers.ownOf(bucket.materialType).address.bits),
      seen.sky, seen.lights, GpuUntypedAddress(buffers.materials.address.bits), GpuUntypedAddress(buffers.materials.address.bits), seen.lightCount, samples, device.samplers(VulkanSamplerInfo(anisotropy = 16f)), Pad()))
  }

  override def close(): Unit = scope.close()
}
