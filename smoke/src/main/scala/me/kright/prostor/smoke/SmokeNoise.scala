package me.kright.prostor.smoke

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuSampler

import scala.collection.immutable.ArraySeq

/** The detail of puffs, made once on the device: billows on billows with their slope. It repeats in each direction. */
private[smoke] final class SmokeNoise(program: VulkanProgram)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val image: VulkanImage = scope.addOrCloseScope(new VulkanImage(VulkanImageInfo("smoke/noise", VulkanFormat.Rgba8, SmokeNumbers.noiseSide, SmokeNumbers.noiseSide, layers = SmokeNumbers.noiseSide, storage = true)))
  /** the layers are mixed by hand */
  val sampler: GpuSampler = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear))
  /** the numbers of its layers among the storage images of the device */
  private val layers: ArraySeq[Int] = ArraySeq.tabulate(SmokeNumbers.noiseSide)(i => image.view(layers = i to i).storage.index)
  /** those that made what is there; null while there is nothing */
  private var madeBy: ArraySeq[VulkanSpirv] | Null = null

  /** before the first list that reads it, and again when a program has put another text in place of its shader */
  def prepare(list: VulkanCommandList): Unit = {
    if (madeBy eq program.stages) return

    val written = list.write(layers.length)(i => layers(i))
    list.writes(image.whole).compute("smoke/noise") { compute =>
      compute.bind(program)
      compute.push(SmokeNoisePush(written))
      compute.dispatch(SmokeNumbers.noiseSide / 8, SmokeNumbers.noiseSide / 8, SmokeNumbers.noiseSide)
    }
    madeBy = program.stages
  }

  /** the list that was to make it never runs */
  def forget(): Unit = madeBy = null

  override def close(): Unit = scope.close()
}
