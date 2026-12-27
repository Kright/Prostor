package me.kright.prostor.gltf

/** The sum of what a file makes us take; it is compared with the limit before the memory is taken. */
final class ByteLimit(val maxBytes: Long) {
  private var taken = 0L

  def take(bytes: Long): Unit = {
    require(bytes <= maxBytes - taken, s"$bytes bytes more after $taken are above the limit, maxBytes = $maxBytes of GltfReader.read")
    taken += bytes
  }
}
