package me.kright.prostor.inspector

private[inspector] final class MemorySums {
  var images, buffers = 0
  var imageBytes, bufferBytes = 0L

  def add(bytes: Long, isImage: Boolean): Unit = {
    if (isImage) {
      images += 1
      imageBytes += bytes
    } else {
      buffers += 1
      bufferBytes += bytes
    }
  }
}
