package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.sound.mixing.Samples
import me.kright.prostor.sound.{SoundBlock, SpaceListener}

/** Near walls as mirrors: in each block it measures what they cover of the patches from which images come, and reads the loudest of these out of what the places have sent. The mixer's. */
private[acoustics] final class MirrorImages(places: Array[EchoPlace], firstWay: Int, most: Int) {
  /** for each place what [[MirrorFinder]] tells */
  val told: Array[SharedNumbers] = Array.fill(places.length)(new SharedNumbers(MirrorFinder.numbers))
  /** more than are heard at once, for those that fade */
  val images: Array[MirrorImage] = Array.tabulate(MirrorImages.slots(most))(i => new MirrorImage(firstWay + i))

  private val histories = Array.fill(places.length)(new PlaceHistory)
  /** What was told last. One is read into while the other is used. */
  private val known = Array.fill(places.length)(new Array[Double](MirrorFinder.numbers))
  private var next = new Array[Double](MirrorFinder.numbers)
  private val hasJumped = new Array[Boolean](places.length)

  /** those of all places that have something, and of each its place */
  private val patches = Array.fill(MirrorImages.planes)(new MirrorPatch)
  private val placeOf = new Array[Int](MirrorImages.planes)
  /** at the listener, and by what the loudest are chosen */
  private val loud, rank = new Array[Double](MirrorImages.planes)
  private var count = 0
  private val isMatched = new Array[Boolean](images.length)

  /** what sounds at each place in this block, before the echoes take it away */
  def send(): Unit = {
    var i = 0
    while (i < places.length) {
      hasJumped(i) = places(i).isUsed && !histories(i).write(places(i))
      i += 1
    }
  }

  /** makes the block of each image
   *
   * @param isOver there are no walls any more, or they shall be no mirrors */
  def listen(listener: SpaceListener, isOver: Boolean): Unit = {
    count = 0
    java.util.Arrays.fill(isMatched, false)
    var i = 0
    while (i < places.length) {
      if (places(i).isUsed && !places(i).isCut && !isOver) measure(i, listener)
      i += 1
    }
    i = 0
    while (i < images.length) {
      val image = images(i)
      java.util.Arrays.fill(image.mirrored, 0.0)
      if (!image.isFree && (isOver || hasJumped(image.place) || places(image.place).isCut)) image.isLeaving = true
      i += 1
    }
    var left = most
    while (left > 0 && takeLoudest()) left -= 1

    i = 0
    while (i < places.length) {
      places(i).isMirrored = false
      i += 1
    }
    i = 0
    while (i < images.length) {
      val image = images(i)
      image.isHeard = false
      if (!image.isFree) {
        val place = image.place
        image.listen(histories(place), listener.x, listener.y, listener.z)
        if (image.isHeard) aim(image, listener)
        if (!image.isFree) places(place).isMirrored = true
      }
      i += 1
    }
  }

  /** the planes of a place, those that are hidden by others, and those that are one wall */
  private def measure(place: Int, listener: SpaceListener): Unit = {
    if (told(place).readList(next)) {
      val before = known(place)
      known(place) = next
      next = before
    }
    val numbers = known(place)
    val first = count
    var at = 1
    while (at < numbers(0) && count < patches.length) {
      val patch = patches(count)
      val plane = numbers(at + MirrorFinder.plane)
      val isMirror = patch.stand(numbers, at, histories(place), listener.x, listener.y, listener.z)
      while (at < numbers(0) && numbers(at + MirrorFinder.plane) == plane) {
        if (isMirror) patch.cover(numbers, at)
        at += MirrorFinder.size
      }
      if (isMirror && patch.finish()) {
        placeOf(count) = place
        count += 1
      }
    }
    var i = first
    while (i < count) {
      var k = first
      while (k < count) {
        if (k != i) patches(i).hideBehind(patches(k))
        k += 1
      }
      i += 1
    }
    i = first
    while (i < count) {
      val patch = patches(i)
      loud(i) = patch.listen() * MirrorImages.shareOf(patch.image) / Math.max(patch.image, 1.0)
      val isHeard = heardFrom(place, patch.normalX, patch.normalY, patch.normalZ, patch) >= 0
      rank(i) = loud(i) * (if (isHeard) MirrorImages.staying else 1.0)
      i += 1
    }
  }

  /** The loudest plane that is left, and with it those beside it that are the same wall as it bends: their mean is heard. */
  private def takeLoudest(): Boolean = {
    var best = -1
    var i = 0
    while (i < count) {
      if (loud(i) > MirrorImages.least && (best < 0 || rank(i) > rank(best))) best = i
      i += 1
    }
    if (best < 0) return false

    val patch = patches(best)
    val place = placeOf(best)
    var normalX, normalY, normalZ, off, sum = 0.0
    java.util.Arrays.fill(mirrored, 0.0)
    java.util.Arrays.fill(open, 0.0)
    i = 0
    while (i < count) {
      val other = patches(i)
      if (loud(i) > 0 && placeOf(i) == place && isOneWall(patch, other)) {
        val share = loud(i)
        normalX += share * other.normalX
        normalY += share * other.normalY
        normalZ += share * other.normalZ
        off -= share * other.behind(patch)
        sum += share
        var band = 0
        while (band < 3) {
          mirrored(band) += other.heard(band)
          open(band) += share * other.open(band)
          band += 1
        }
        loud(i) = 0
      }
      i += 1
    }
    val one = 1 / Math.sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ)
    normalX *= one
    normalY *= one
    normalZ *= one
    // through a place as far from the middle of the loudest as they are on the mean
    val distance = normalX * patch.x + normalY * patch.y + normalZ * patch.z + off / sum
    val image = imageFor(place, normalX, normalY, normalZ, patch)
    if (image != null) {
      image.normalX = normalX
      image.normalY = normalY
      image.normalZ = normalZ
      image.distance = distance
      var band = 0
      while (band < 3) {
        // a patch that is covered by two is covered once
        image.mirrored(band) = Math.min(mirrored(band), 1.0)
        image.open(band) = open(band) / sum
        band += 1
      }
    }
    true
  }

  /** sums over the planes of a wall */
  private val mirrored, open = new Array[Double](3)

  private def isOneWall(one: MirrorPatch, other: MirrorPatch): Boolean =
    (one eq other) || (one.normalX * other.normalX + one.normalY * other.normalY + one.normalZ * other.normalZ > MirrorPatch.alike &&
      Math.abs(one.behind(other)) < MirrorImages.thick && Math.abs(other.behind(one)) < MirrorImages.thick)

  /** that which has been heard from there, or a new one, if any is free */
  private def imageFor(place: Int, normalX: Double, normalY: Double, normalZ: Double, patch: MirrorPatch): MirrorImage | Null = {
    var found = heardFrom(place, normalX, normalY, normalZ, patch)
    if (found < 0) {
      found = 0
      while (found < images.length && !images(found).isFree) found += 1
      if (found == images.length) return null
      images(found).begin(place, isLoud = Math.max(mirrored(0), Math.max(mirrored(1), mirrored(2))) > MirrorImages.loudAtOnce)
    }
    isMatched(found) = true
    images(found)
  }

  /** which image was behind this plane in the last block and has not been found yet in this; -1 for none */
  private def heardFrom(place: Int, normalX: Double, normalY: Double, normalZ: Double, patch: MirrorPatch): Int = {
    var i = images.length - 1
    while (i >= 0) {
      val image = images(i)
      if (!isMatched(i) && !image.isLeaving && image.place == place && image.normalX * normalX + image.normalY * normalY + image.normalZ * normalZ > MirrorPatch.alike &&
        Math.abs(image.normalX * patch.x + image.normalY * patch.y + image.normalZ * patch.z - image.distance) < MirrorImages.thick) return i
      i -= 1
    }
    -1
  }

  private def aim(image: MirrorImage, listener: SpaceListener): Unit = {
    val turn = Pga3dRotor(s = listener.s, xy = listener.xy, xz = listener.xz, yz = listener.yz)
    val one = 1 / turn.normSquare
    val to = turn.reverseSandwich(Pga3dVector(image.toX * one, image.toY * one, image.toZ * one))
    val block = image.block
    block.fromX = if (block.isFirst) to.x else block.toX
    block.fromY = if (block.isFirst) to.y else block.toY
    block.fromZ = if (block.isFirst) to.z else block.toZ
    block.toX = to.x
    block.toY = to.y
    block.toZ = to.z
    block.metres = MirrorImages.farthest
    if (listener.from != 1 || listener.to != 1) Samples.multiply(block.samples, listener.from, listener.to)
    block.left = listener.left
    block.right = listener.right
  }
}


private[acoustics] object MirrorImages {
  /** Metres from the listener to an image: up to the first it is heard as one, from the second on as an echo, and between them as both, with one power. The library is told of it. */
  inline val nearest = 25.0
  inline val farthest = 40.0
  /** as the echoes have it */
  inline val metresOfSample = PhononSimulator.speed / SoundBlock.rate
  /** planes of all places that are measured at most */
  private inline val planes = 24
  /** of the sound a metre away: −80 dB */
  private inline val least = 1e-4
  /** of a whole mirror: what is more from its first block on has not come by driving */
  private inline val loudAtOnce = 0.25
  /** of the loudness of one that is heard: two that are nearly as loud shall not take turns */
  private inline val staying = 1.5
  /** metres from one plane to another that are one wall */
  private inline val thick = 0.3

  def slots(most: Int): Int = 2 * most

  /** of the pressure; the rest of its power is in the echoes */
  def shareOf(image: Double): Double = if (image <= nearest) 1 else if (image >= farthest) 0 else Math.cos(Math.PI / 2 * (image - nearest) / (farthest - nearest))
}
