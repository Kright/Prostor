package me.kright.prostor.scene

import me.kright.prostor.vulkan.VulkanDevice

/** What the images of a scene take, against `imageBytes` of its [[SceneLimits]]. Any thread. */
final class ImageBudget(val limit: Long)(using device: VulkanDevice) {
  private var takenBytes = 0L
  private var returningBytes = 0L

  /** those that are [[returning]] too */
  def taken: Long = synchronized(takenBytes)

  /** of images that are closed, and free when all frames that may read them are done */
  def returning: Long = synchronized(returningBytes)

  /** Whether there is room now for an image whose levels have so many bytes; the device takes up to 2 KB more. */
  def fits(bytes: Long): Boolean = bytes <= limit - taken

  private[scene] def take(what: String, bytes: Long): Unit = synchronized {
    requireRoom(what, bytes)
    takenBytes += bytes
  }

  private[scene] def requireRoom(what: String, bytes: Long): Unit = synchronized {
    if (!fits(bytes)) {
      throw new SceneLimitException(what, bytes, s"$what takes $bytes bytes and does not fit: of $limit for images ${limit - takenBytes} are free" +
        (if (returningBytes > 0) s", $returningBytes more when the frames that may read closed ones are done" else "") +
        ". Close models that are not needed, or give the scene more `imageBytes` of `SceneLimits`")
    }
  }

  /** after the image was closed */
  private[scene] def giveLater(bytes: Long): Unit = {
    synchronized(returningBytes += bytes)
    device.lifetimes.closeLater { () =>
      synchronized {
        returningBytes -= bytes
        takenBytes -= bytes
      }
    }
  }
}
