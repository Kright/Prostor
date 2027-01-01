package me.kright.prostor.acoustics

/** The patch of a wall from which the image of a place comes, and how much of it is there: three lines along the wall, one above the other, each in 16 parts. The mixer's, one for each plane. */
private[acoustics] final class MirrorPatch {
  /** 0 to 1 for each part of each line */
  private val covered = new Array[Double](MirrorPatch.lines * MirrorPatch.parts)
  /** of it, what nothing hides */
  private val seen = new Array[Double](MirrorPatch.lines * MirrorPatch.parts)

  /** the plane, its normal towards the place, and how far this and the listener are from it */
  var normalX, normalY, normalZ, distance = 0.0
  var fromPlace, fromListener = 0.0
  /** metres from the image to the listener */
  var image = 0.0
  /** the middle of the patch */
  var x, y, z = 0.0
  /** half its length, metres, for the lowest band: along the wall, and up */
  private var long, high = 0.0
  /** the horizontal direction in the plane, and that up in it */
  private var alongX, alongZ, upX, upY, upZ = 0.0
  /** on the mean of what covers it: what is mirrored of the pressure in each band, what comes through twice, and what is open on the way */
  val mirrored, through, open: Array[Double] = new Array[Double](3)
  /** of all that the band sends, what is mirrored to the listener, were its way open */
  val heard: Array[Double] = new Array[Double](3)
  private var weight = 0.0

  /** @return false if there is nothing to be mirrored */
  def stand(numbers: Array[Double], at: Int, place: PlaceHistory, listenerX: Double, listenerY: Double, listenerZ: Double): Boolean = {
    val plane = at + WallTriangle.normal
    val side = Math.signum(numbers(plane) * listenerX + numbers(plane + 1) * listenerY + numbers(plane + 2) * listenerZ - numbers(plane + 3))
    normalX = side * numbers(plane)
    normalY = side * numbers(plane + 1)
    normalZ = side * numbers(plane + 2)
    distance = side * numbers(plane + 3)
    fromListener = normalX * listenerX + normalY * listenerY + normalZ * listenerZ - distance
    look(place, listenerX, listenerY, listenerZ)
    if (fromListener < MirrorPatch.nearest || fromPlace < MirrorPatch.nearest) return false
    // what is heard now was sent a little earlier
    place.look(Math.max((image - place.metres) / MirrorImages.metresOfSample, 0.0))
    look(place, listenerX, listenerY, listenerZ)
    if (fromPlace < MirrorPatch.nearest || image > MirrorImages.farthest) return false

    val share = fromPlace / (fromPlace + fromListener)
    x = place.x - normalX * fromPlace + (listenerX - place.x - normalX * (fromListener - fromPlace)) * share
    y = place.y - normalY * fromPlace + (listenerY - place.y - normalY * (fromListener - fromPlace)) * share
    z = place.z - normalZ * fromPlace + (listenerZ - place.z - normalZ * (fromListener - fromPlace)) * share
    val radius = Math.sqrt(MirrorPatch.lengths(0) * image * share * (1 - share))
    high = Math.max(radius, MirrorPatch.smallest)
    // met at a slant it is an ellipse
    long = Math.max(radius * Math.min(image / (fromPlace + fromListener), MirrorPatch.longest), MirrorPatch.smallest)
    val flat = Math.sqrt(normalX * normalX + normalZ * normalZ)
    alongX = normalZ / flat
    alongZ = -normalX / flat
    upX = -normalY * normalX / flat
    upY = flat
    upZ = -normalY * normalZ / flat
    java.util.Arrays.fill(covered, 0.0)
    java.util.Arrays.fill(mirrored, 0.0)
    java.util.Arrays.fill(through, 0.0)
    java.util.Arrays.fill(open, 0.0)
    weight = 0
    true
  }

  private def look(place: PlaceHistory, listenerX: Double, listenerY: Double, listenerZ: Double): Unit = {
    fromPlace = normalX * place.x + normalY * place.y + normalZ * place.z - distance
    val (wayX, wayY, wayZ) = (listenerX - place.x, listenerY - place.y, listenerZ - place.z)
    image = Math.sqrt(Math.max(wayX * wayX + wayY * wayY + wayZ * wayZ + 4 * fromPlace * fromListener, 0.0))
  }

  /** a triangle of the plane */
  def cover(numbers: Array[Double], at: Int): Unit = {
    val (firstAlong, firstUp) = (along(numbers, at), up(numbers, at))
    val (secondAlong, secondUp) = (along(numbers, at + 3), up(numbers, at + 3))
    val (thirdAlong, thirdUp) = (along(numbers, at + 6), up(numbers, at + 6))
    var sum = 0.0
    var line = 0
    while (line < MirrorPatch.lines) {
      val height = MirrorPatch.heights(line) * high
      least = Double.PositiveInfinity
      most = Double.NegativeInfinity
      cross(firstAlong, firstUp, secondAlong, secondUp, height)
      cross(secondAlong, secondUp, thirdAlong, thirdUp, height)
      cross(thirdAlong, thirdUp, firstAlong, firstUp, height)
      if (most > least) sum += fill(line * MirrorPatch.parts, least / long, most / long)
      line += 1
    }
    if (sum > 0) {
      weight += sum
      var band = 0
      while (band < 3) {
        mirrored(band) += sum * numbers(at + WallTriangle.mirrored + band)
        through(band) += sum * numbers(at + WallTriangle.through + band)
        open(band) += sum * numbers(at + MirrorFinder.open + band)
        band += 1
      }
    }
  }

  private var least, most = 0.0

  /** where an edge meets a line */
  private def cross(fromAlong: Double, fromUp: Double, toAlong: Double, toUp: Double, height: Double): Unit = if (fromUp < height != toUp < height) {
    val at = fromAlong + (toAlong - fromAlong) * (height - fromUp) / (toUp - fromUp)
    least = Math.min(least, at)
    most = Math.max(most, at)
  }

  /** @param from of a line, −1 to 1 within the patch */
  private def fill(line: Int, from: Double, to: Double): Double = {
    val (first, last) = ((Math.max(from, -1) + 1) * MirrorPatch.parts / 2, (Math.min(to, 1) + 1) * MirrorPatch.parts / 2)
    if (last <= first) return 0
    var part = first.toInt
    while (part < last) {
      covered(line + part) += Math.min(last, part + 1) - Math.max(first, part)
      part += 1
    }
    last - first
  }

  /** @return false if nothing of it is there */
  def finish(): Boolean = {
    if (weight == 0) return false
    var band = 0
    while (band < 3) {
      mirrored(band) /= weight
      through(band) /= weight
      open(band) /= weight
      band += 1
    }
    var i = 0
    while (i < covered.length) {
      // what lies there twice, for each of its sides, is one
      covered(i) = Math.min(covered(i), 1.0)
      seen(i) = covered(i)
      i += 1
    }
    true
  }

  /** What stands along it nearer to both takes its part away, the far side of a post too. Others cross the way somewhere else, and [[MirrorFinder]] looks for those. */
  def hideBehind(other: MirrorPatch): Unit = {
    val isAlong = normalX * other.normalX + normalY * other.normalY + normalZ * other.normalZ > MirrorPatch.alike
    if (!isAlong || other.behind(this) < MirrorPatch.nearest) return
    // the parts of the one in those of the other
    val scale = long / other.long
    val shift = ((x - other.x) * other.alongX + (z - other.z) * other.alongZ) / other.long
    val solid = 1 - other.through(1)
    var part = 0
    while (part < MirrorPatch.parts) {
      val at = Math.clamp((((part + 0.5) * 2 / MirrorPatch.parts - 1) * scale + shift + 1) * MirrorPatch.parts / 2 - 0.5, 0.0, MirrorPatch.parts - 1.001)
      val whole = at.toInt
      var line = 0
      while (line < covered.length) {
        val hidden = other.covered(line + whole) + (other.covered(line + whole + 1) - other.covered(line + whole)) * (at - whole)
        seen(line + part) *= 1 - hidden * solid
        line += MirrorPatch.parts
      }
      part += 1
    }
  }

  /** metres that the middle of another lies behind this one, seen from the listener */
  def behind(other: MirrorPatch): Double = distance - (normalX * other.x + normalY * other.y + normalZ * other.z)

  /** @return the most of a band, of what is open too */
  def listen(): Double = {
    var loudest = 0.0
    var band = 0
    while (band < 3) {
      // a shorter wave comes from a smaller patch
      val narrow = Math.max(MirrorPatch.widths(band), MirrorPatch.smallest / long)
      var sum = 0.0
      var part = 0
      while (part < MirrorPatch.parts) {
        val window = MirrorPatch.until(((part + 1) * 2.0 / MirrorPatch.parts - 1) / narrow) - MirrorPatch.until((part * 2.0 / MirrorPatch.parts - 1) / narrow)
        if (window > 0) {
          var line = 0
          while (line < MirrorPatch.lines) {
            sum += window * MirrorPatch.weights(band * MirrorPatch.lines + line) * seen(line * MirrorPatch.parts + part)
            line += 1
          }
        }
        part += 1
      }
      heard(band) = sum * mirrored(band)
      loudest = Math.max(loudest, heard(band) * open(band))
      band += 1
    }
    loudest
  }

  private def along(numbers: Array[Double], at: Int): Double = (numbers(at) - x) * alongX + (numbers(at + 2) - z) * alongZ

  private def up(numbers: Array[Double], at: Int): Double = (numbers(at) - x) * upX + (numbers(at + 1) - y) * upY + (numbers(at + 2) - z) * upZ
}


private[acoustics] object MirrorPatch {
  inline val lines = 3
  inline val parts = 16
  /** metres: who is nearer to a wall is as good as in it, and what is thinner has one side */
  private inline val nearest = 0.02
  /** a cosine: 10° */
  inline val alike = 0.985
  /** metres of half a patch: with less a post would come and go within a block */
  private inline val smallest = 0.3
  private inline val longest = 4.0
  /** waves of 500, 2000 and 11 000 Hz, metres; and how wide their patches are over the first */
  private val lengths = Array(0.68, 0.17, 0.031)
  private val widths = lengths.map(length => Math.sqrt(length / lengths(0)))
  /** Of a line over the middle, in halves of the patch. None is below: there the ground mirrors what is above it. */
  private val heights = Array(0.0, 0.35, 0.7)
  /** of each line for each band */
  private val weights = Array(0.5, 0.3, 0.2, 0.8, 0.2, 0.0, 1.0, 0.0, 0.0)

  /** the share of a patch that lies before a place in it, −1 to 1: its middle counts most, its ends nothing */
  private def until(at: Double): Double = if (at <= -1) 0 else if (at >= 1) 1 else (2 + 3 * at - at * at * at) / 4
}
