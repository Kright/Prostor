package me.kright.prostor.sky

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.*

/** Where clouds stand in a tile that repeats, by the seed, and the billows of all of them. */
private[sky] final class CloudMap(programs: CloudPrograms)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val places: VulkanImage = scope.addOrCloseScope(SkyPrograms.table("clouds/map", TableSize(SkyNumbers.cloudMapSide, SkyNumbers.cloudMapSide),
    mips = VulkanImageInfo.fullMipLevels(SkyNumbers.cloudMapSide, SkyNumbers.cloudMapSide)))
  val billows: VulkanImage = scope.addOrCloseScope(SkyPrograms.table("clouds/billows", TableSize(128, 128), layers = 64, VulkanFormat.Rg8, mips = 6))
  private val layers = Array.tabulate(billows.arrayLayers)(i => billows.view(mips = 0 to 0, layers = i to i).storage.index)
  private val placesTarget = places.view(mips = 0 to 0)
  private val billowsTarget = billows.view(mips = 0 to 0)
  private val placesMips = new MipChain(places)
  private val billowsMips = new MipChain(billows)
  private var hasBillows = false
  private var hasPlaces = false
  private var seed = 0

  def prepare(list: VulkanCommandList, seed: Int): Unit = {
    if (!hasBillows) fillBillows(list)
    if (!isOf(seed)) fillPlaces(list, seed)
  }

  /** whether pictures of this seed may stand on it */
  def isOf(seed: Int): Boolean = hasPlaces && this.seed == seed

  def forget(): Unit = {
    hasBillows = false
    hasPlaces = false
  }

  override def close(): Unit = scope.close()

  private def fillBillows(list: VulkanCommandList): Unit = {
    val written = list.write(layers.length)(i => layers(i))
    list.writes(billowsTarget).compute("clouds/billows") { compute =>
      compute.bind(programs.billows)
      compute.push(CloudBillowsPush(written, billows.info.width, layers.length))
      compute.dispatch(Math.ceilDiv(billows.info.width, 8), Math.ceilDiv(billows.info.height, 8), layers.length)
    }
    billowsMips.fill(list)
    hasBillows = true
  }

  private def fillPlaces(list: VulkanCommandList, seed: Int): Unit = {
    val side = SkyNumbers.cloudMapSide
    val ofFill = new CloseableScope
    val fields = ofFill(new VulkanBuffer[Float]("clouds/fields", side * side))
    val counts = ofFill(new VulkanBuffer[Int]("clouds/counts", 4096))
    list.clear(counts, 0, 4096)

    def go(pass: Int, groups: Int): Unit = list.writes(fields).writes(counts).writes(placesTarget).compute("clouds/map") { compute =>
      compute.bind(programs.map)
      compute.push(CloudMapPush(fields.output, counts.output, placesTarget.storage, side, countOfCounts = 4096, seed, pass))
      compute.dispatch(groups, groups, 1)
    }

    go(pass = 0, side / 8)
    go(pass = 1, 1)
    go(pass = 2, side / 8)
    placesMips.fill(list)
    // they live until the list is done
    ofFill.close()
    this.seed = seed
    hasPlaces = true
  }
}
