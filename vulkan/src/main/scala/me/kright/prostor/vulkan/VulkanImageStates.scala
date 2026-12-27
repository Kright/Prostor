package me.kright.prostor.vulkan

/** The last use of each part (a mip of a layer) of the images one list has touched, and the barriers that follow. A list knows only its
 * own: it finds an image in [[VulkanImage.rest]] and brings it back there. */
private[vulkan] final class VulkanImageStates(barriers: VulkanBarriers) {
  private var images = new Array[VulkanImage | Null](16)
  /** of the parts of an image in the three arrays below */
  private var starts = new Array[Int](16)
  private var count = 0
  /** null: nothing was ever in the part */
  private var uses = new Array[VulkanImageUse | Null](64)
  /** read before this list has written there */
  private var needed = new Array[Boolean](64)
  /** what the list leaves there; null: it has not written */
  private var left = new Array[VulkanLeft | Null](64)
  /** the pass that uses the part */
  private var passes = new Array[Int](64)
  private var pass = 0
  private var partCount = 0

  def isEmpty: Boolean = count == 0

  def has(image: VulkanImage): Boolean = indexOf(image) >= 0

  /** an image just made, or one whose content is to be dropped, whose layout is undefined yet */
  def addNew(image: VulkanImage): Unit = {
    add(image, null)
  }

  /** gathers the barriers before commands that use these parts so */
  def use(image: VulkanImage, firstMip: Int, mipCount: Int, firstLayer: Int, layerCount: Int, wanted: VulkanImageUse): Unit = {
    use(image, firstMip, mipCount, firstLayer, layerCount, wanted, reads = !wanted.writes || wanted == VulkanImageUse.CopyWithin,
      leaves = if (wanted.writes) VulkanLeft.Stored else null)
  }

  /** [[use]] by the next pass: until [[endPass]] these parts stay so
   *
   * @param loads what it writes is added to what was there
   * @param drops nothing is there after it */
  def take(view: VulkanImageView, wanted: VulkanImageUse, loads: Boolean = false, drops: Boolean = false): Unit = {
    use(view.image, view.firstMip, view.mipCount, view.firstLayer, view.layerCount, wanted, loads, if (drops) VulkanLeft.Nothing else VulkanLeft.Stored)
    val start = startOf(view.image)
    foreachPart(view.image, view.firstMip, view.mipCount, view.firstLayer, view.layerCount)((_, _, part) => passes(start + part) = pass)
  }

  def endPass(): Unit = {
    pass += 1
  }

  /** gathers the barriers that bring to rest all that the pass has not taken */
  def rest(): Unit = {
    var i = 0
    while (i < count) {
      val image = images(i).nn
      move(image, starts(i), 0, image.info.mipLevels, 0, image.arrayLayers, image.rest)
      i += 1
    }
  }

  /** Refuses a list that reads what nobody has written.
   *
   * @param submitted the lists of the same submit, this one is at `index` */
  def requireStored(submitted: java.util.ArrayList[VulkanCommandList], index: Int): Unit = {
    var i = 0
    while (i < count) {
      val image = images(i).nn
      val start = starts(i)
      foreachPart(image, 0, image.info.mipLevels, 0, image.arrayLayers) { (mip, layer, part) =>
        if (needed(start + part) && !isStoredBefore(submitted, index, image, part)) {
          throw new IllegalStateException(s"the list \"${submitted.get(index).label}\": ${nothingIn(image, mip, layer)}")
        }
      }
      i += 1
    }
  }

  /** by this list so far, else by those submitted before */
  def holds(image: VulkanImage, part: Int): Boolean = {
    val last = leftIn(image, part)
    if (last == null) image.stored(part) else last == VulkanLeft.Stored
  }

  /** what the list has written is there for the lists submitted after it */
  def store(): Unit = {
    var i = 0
    while (i < count) {
      val stored = images(i).nn.stored
      var part = 0
      while (part < stored.length) {
        val now = left(starts(i) + part)
        if (now != null) stored(part) = now == VulkanLeft.Stored
        part += 1
      }
      i += 1
    }
  }

  def clear(): Unit = {
    java.util.Arrays.fill(images.asInstanceOf[Array[AnyRef | Null]], 0, count, null)
    count = 0
    partCount = 0
  }

  private def use(image: VulkanImage, firstMip: Int, mipCount: Int, firstLayer: Int, layerCount: Int, wanted: VulkanImageUse,
                  reads: Boolean, leaves: VulkanLeft | Null): Unit = {
    val start = startOf(image)
    foreachPart(image, firstMip, mipCount, firstLayer, layerCount) { (mip, layer, part) =>
      val last = left(start + part)
      if (reads && last == null) needed(start + part) = true
      if (reads && (last eq VulkanLeft.Nothing)) throw new IllegalStateException(nothingIn(image, mip, layer))
      if (leaves != null) left(start + part) = leaves
    }
    move(image, start, firstMip, mipCount, firstLayer, layerCount, wanted)
  }

  /** by the lists of this submit, or else by those before it */
  private def isStoredBefore(submitted: java.util.ArrayList[VulkanCommandList], index: Int, image: VulkanImage, part: Int): Boolean = {
    var i = index - 1
    while (i >= 0) {
      val last = submitted.get(i).images.leftIn(image, part)
      if (last != null) return last == VulkanLeft.Stored
      i -= 1
    }
    image.stored(part)
  }

  private def leftIn(image: VulkanImage, part: Int): VulkanLeft | Null = {
    val index = indexOf(image)
    if (index < 0) null else left(starts(index) + part)
  }

  private def nothingIn(image: VulkanImage, mip: Int, layer: Int): String =
    s"mip $mip of layer $layer of ${image.label} is copied or loaded by a pass, and nothing is there: it was never written, or a pass with " +
      "`store = false` was the last"

  private def move(image: VulkanImage, start: Int, firstMip: Int, mipCount: Int, firstLayer: Int, layerCount: Int,
                   wanted: VulkanImageUse): Unit = {
    val first = uses(start + image.part(firstMip, firstLayer))
    var isUniform = true
    foreachPart(image, firstMip, mipCount, firstLayer, layerCount) { (_, _, part) =>
      if ((uses(start + part) ne first) || isTaken(start + part)) isUniform = false
    }

    if (isUniform) {
      if (needsBarrier(first, wanted)) barriers.image(image, firstMip, mipCount, firstLayer, layerCount, first, wanted)
    } else foreachPart(image, firstMip, mipCount, firstLayer, layerCount) { (mip, layer, part) =>
      val last = uses(start + part)
      if (!isTaken(start + part) && needsBarrier(last, wanted)) barriers.image(image, mip, 1, layer, 1, last, wanted)
    }
    foreachPart(image, firstMip, mipCount, firstLayer, layerCount) { (_, _, part) =>
      if (!isTaken(start + part)) uses(start + part) = wanted
    }
  }

  private def needsBarrier(last: VulkanImageUse | Null, wanted: VulkanImageUse): Boolean = (last ne wanted) || wanted.writes

  private def isTaken(part: Int): Boolean = passes(part) == pass

  private def startOf(image: VulkanImage): Int = {
    val index = indexOf(image)
    if (index >= 0) starts(index) else add(image, image.rest)
  }

  /** from the end: uploads fill one image after another */
  private def indexOf(image: VulkanImage): Int = {
    var i = count - 1
    while (i >= 0 && (images(i) ne image)) i -= 1
    i
  }

  private def add(image: VulkanImage, use: VulkanImageUse | Null): Int = {
    val start = partCount
    val end = start + image.stored.length
    if (count == images.length) {
      images = java.util.Arrays.copyOf(images.asInstanceOf[Array[AnyRef]], count * 2).asInstanceOf[Array[VulkanImage | Null]]
      starts = java.util.Arrays.copyOf(starts, count * 2)
    }
    if (end > uses.length) growParts(Math.max(end, uses.length * 2))

    images(count) = image
    starts(count) = start
    count += 1
    partCount = end
    var i = start
    while (i < end) {
      uses(i) = use
      needed(i) = false
      left(i) = null
      passes(i) = pass - 1
      i += 1
    }
    start
  }

  private def growParts(size: Int): Unit = {
    uses = java.util.Arrays.copyOf(uses.asInstanceOf[Array[AnyRef]], size).asInstanceOf[Array[VulkanImageUse | Null]]
    needed = java.util.Arrays.copyOf(needed, size)
    left = java.util.Arrays.copyOf(left.asInstanceOf[Array[AnyRef]], size).asInstanceOf[Array[VulkanLeft | Null]]
    passes = java.util.Arrays.copyOf(passes, size)
  }

  private inline def foreachPart(image: VulkanImage, firstMip: Int, mipCount: Int, firstLayer: Int, layerCount: Int)
                                (inline body: (Int, Int, Int) => Unit): Unit = {
    var mip = firstMip
    while (mip < firstMip + mipCount) {
      var layer = firstLayer
      while (layer < firstLayer + layerCount) {
        body(mip, layer, image.part(mip, layer))
        layer += 1
      }
      mip += 1
    }
  }
}
