package me.kright.prostor.light.shadow

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.matrix.Matrix4d
import me.kright.prostor.scene.{Scene, ShadowDraws, ShadowMapOwner, ViewKind}
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanRenderCommands}

import scala.collection.mutable.ArrayBuffer

/** The parts of [[LampMap]]s that one list draws. */
private[light] final class MapViews {
  private var draws: ShadowDraws | Null = null
  private var count = 0
  private var sum = 0L
  private val numbers = new Array[Int](ShadowDraws.mostViews)
  private val tiles = ShadowTile.array(ShadowDraws.mostViews)
  private val clips = ArrayBuffer[ArrayView2dFlat[Double]]()
  private val parts = ArrayBuffer[TileRectangle]()

  def begin(draws: ShadowDraws): Unit = {
    this.draws = draws
    count = 0
    sum = 0
  }

  def texels: Long = sum

  /** views that find room yet */
  def left: Int = ShadowDraws.mostViews - draws.nn.size

  /** asks for the stale parts, which are stale no more */
  def add(map: LampMap, owner: ShadowMapOwner, number: Int, expected: Int, except: Int): Unit = {
    for (face <- FastRange(map.faces)) {
      val stale = map.stale(face)
      if (!stale.isEmpty) {
        if (count == clips.length) {
          clips += Matrix4d(new Array[Double](16))
          parts += new TileRectangle
        }
        map.writeClip(face, clips(count))
        tiles(count) = map.tiles(face)
        parts(count).clear()
        parts(count).add(stale.left, stale.top, stale.right, stale.bottom)
        numbers(count) = draws.nn.add(clips(count), ViewKind.Shadow, owner, MapViews.tag(number, face), expected, except, lensesCast = false)
        sum += stale.texels
        stale.clear()
        count += 1
      }
    }
  }

  def draw(list: VulkanCommandList, scene: Scene, atlas: ShadowAtlas): Unit = {
    for (page <- FastRange(atlas.pageLimit)) {
      val first = nextOf(page, 0)
      if (first < count) {
        draws.nn.declareReads(list, scene)
        list.render(atlas.pageOf(tiles(first)).continued(list)) { render =>
          var i = first
          while (i < count) {
            within(render, i)
            render.clearDepth(0f)
            i = nextOf(page, i + 1)
          }
          i = first
          while (i < count) {
            within(render, i)
            draws.nn.draw(render, scene, numbers(i))
            i = nextOf(page, i + 1)
          }
        }
      }
    }
  }

  private def nextOf(page: Int, from: Int): Int = {
    var i = from
    while (i < count && tiles(i).page != page) i += 1
    i
  }

  private def within(render: VulkanRenderCommands, i: Int): Unit = {
    val part = parts(i)
    render.within(tiles(i).x + part.left, tiles(i).y + part.top, part.width, part.height)
  }
}


private[light] object MapViews {
  /** of a face, for [[ShadowMapOwner]] */
  def tag(number: Int, face: Int): Int = number * 6 + face

  def numberOf(tag: Int): Int = tag / 6

  def faceOf(tag: Int): Int = tag % 6
}
