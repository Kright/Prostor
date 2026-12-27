package me.kright.prostor.scene.cull

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{computeProgram, CullView, SceneDraws, given}
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Finds which pieces of the objects that a [[CullPass]] has seen are seen themselves, and writes the commands of all: in place of a [[StartsPass]] and a [[CommandsPass]]
 * alone, and in the same order. `scene/DESIGN.md`, 4. */
private[scene] final class MeshletPasses(compiler: ShaderCompiler, starts: StartsPass)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val count = program("count", MeshletShaders.count)
  private val batches = program("batches", MeshletShaders.batches)
  private val cull = program("cull", MeshletShaders.cull)
  private val cullUncovered = program("cull_uncovered", MeshletShaders.cullUncovered)
  private val commands = program("commands", MeshletShaders.commands)
  private val ordinary = scope.addOrCloseScope(new CommandsPass(compiler, hasMeshlets = true))

  /** @param views   that the objects are culled by
   *  @param pyramid of [[MeshletDraws.eyes]]; null: what is behind other things is not known
   *  @param least   pieces of a version that does not go whole */
  def record(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView], pyramid: DepthPyramid | Null, least: Int): Unit = {
    val (seen, own) = (draws.selection, draws.meshlets)
    val (counts, batchStarts, runs) = (draws.starts.buffer, own.starts.buffer, own.runs.buffer)
    val groups = ObjectGroups.countFor(seen.objectCount)
    val frame = write(list, draws, views, least)

    // a batch that nobody writes is none
    list.clear(own.batches.buffer, 0, own.room + 1)
    declare(list, draws)
    list.compute("meshlets/count") { compute =>
      compute.bind(count)
      compute.push(MeshletPush(frame))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
    list.writes(batchStarts).compute("meshlets/starts") { compute =>
      starts.sum(compute, batchStarts.output, lengths = after(batchStarts, seen.bucketCount * groups), rows = seen.bucketCount, groups)
    }
    declare(list, draws)
    list.compute("meshlets/batches") { compute =>
      compute.bind(batches)
      compute.push(MeshletPush(frame))
      ObjectGroups.dispatch(compute, seen.objectCount)
    }
    declare(list, draws)
    list.compute(if (pyramid == null) "meshlets/cull" else "meshlets/cull_uncovered") { compute =>
      if (pyramid == null) {
        compute.bind(cull)
        compute.push(MeshletPush(frame))
      } else {
        compute.bind(cullUncovered)
        compute.push(MeshletUncoveredPush(frame, pyramid.image.whole.textureArray))
      }
      ObjectGroups.dispatchGroups(compute, own.room + 1)
    }
    list.writes(counts).writes(draws.lengths.buffer).writes(runs).compute("starts") { compute =>
      starts.sum(compute, counts.output, draws.lengths.buffer.output, draws.allLists * draws.rowCount, groups)
      starts.sum(compute, runs.output, lengths = after(runs, draws.allLists * (own.room + 1)), rows = draws.allLists, groups = own.room + 1)
    }
    declare(list, draws)
    ordinary.record(list, draws, frame)
    declare(list, draws)
    list.compute("meshlets/commands") { compute =>
      compute.bind(commands)
      compute.push(MeshletPush(frame))
      ObjectGroups.dispatchGroups(compute, own.room)
    }
  }

  override def close(): Unit = scope.close()

  /** All that a [[MeshletFrame]] points to, whichever part of it a pass needs: each waits for the one before it anyway. */
  private def declare(list: VulkanCommandList, draws: SceneDraws): Unit = {
    val (seen, own) = (draws.selection, draws.meshlets)
    list.reads(seen.buffers.bounds).reads(seen.buffers.places).reads(seen.buffers.versions).reads(seen.buffers.versionMeshlets.nn).reads(seen.chosen.buffer).reads(draws.seen.buffer)
      .writes(draws.drawn.buffer).writes(draws.commands.buffer).writes(draws.starts.buffer)
      .writes(own.starts.buffer).writes(own.firsts.buffer).writes(own.batches.buffer).writes(own.bits.buffer).writes(own.runs.buffer).writes(own.gaps.buffer)
    if (own.isCounted) list.writes(own.leftOut)
  }

  private def write(list: VulkanCommandList, draws: SceneDraws, views: ArraySeq[CullView], least: Int): GpuAddress[MeshletFrame] = {
    val (seen, own) = (draws.selection, draws.meshlets)
    list.write(MeshletFrame(
      origin = seen.viewpoint.origin.wholeMetres,
      objects = seen.objectCount,
      bounds = seen.buffers.bounds.address,
      chosen = seen.chosen.buffer.address,
      stands = seen.buffers.places.address,
      versions = seen.buffers.versions.address,
      meshlets = seen.buffers.versionMeshlets.nn.address,
      words = seen.buffers.indices.address,
      views = list.write(views.length)(i => views(i)),
      eyes = list.write(own.eyes.length)(i => own.eyes(i)),
      buckets = seen.writeMeshletBuckets(list),
      seen = draws.seen.buffer.address,
      drawn = draws.drawn.buffer.output,
      commands = draws.commands.buffer.output,
      counts = draws.starts.buffer.output,
      starts = own.starts.buffer.output,
      firsts = own.firsts.buffer.output,
      batches = own.batches.buffer.output,
      bits = own.bits.buffer.output,
      runs = own.runs.buffer.output,
      gaps = own.gaps.buffer.output,
      leftOut = own.leftOutOutput,
      viewCount = views.length,
      lists = draws.allLists,
      rows = draws.rowCount,
      bucketCount = seen.bucketCount,
      samples = draws.samples,
      room = own.room,
      places = draws.drawnInLists,
      depthShift = draws.depthListOf(0),
      least = least,
      isCounted = if (own.isCounted) 1 else 0,
      // two corners meet the side between them if each moves by a step both ways: 2 * sqrt(2), and what floats lose
      snap = 3f / device.physical.pixelSteps))
  }

  private def after(buffer: VulkanBuffer[Int], count: Int): GpuOutput[Int] = GpuOutput(buffer.output.bits + count.toLong * buffer.elementBytes)

  private def program(name: String, shader: GlslPiece): VulkanProgram = scope.addOrCloseScope(compiler.computeProgram(s"scene/meshlets/$name", shader))
}
