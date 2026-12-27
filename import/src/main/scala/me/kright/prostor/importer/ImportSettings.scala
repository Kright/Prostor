package me.kright.prostor.importer

/** What a model is prepared for. One value for [[ModelImport]] and all of [[ModelCache]], for a model that a tool has prepared with another one is not found.
 *
 * @param compress      false for devices without BC: the same images in RGBA8
 * @param meshlets      whether drawn meshes are cut into pieces that a scene may leave out one by one, `Mesh.meshlets`
 * @param maxImageBytes of all images of a model, unpacked: a small file may hold gigabytes. A larger model is refused */
final case class ImportSettings(compress: Boolean = true, meshlets: Boolean = false, maxImageBytes: Long = ImportSettings.defaultImageBytes) derives CanEqual {
  /** Models of another one are other files. Without meshlets it says nothing of them: files from before them stay good. The limit changes no model. */
  private[importer] def print: String = {
    val images = s"${if (compress) "blocks" else "RGBA8"}, images ${ImageCache.version}"
    if (meshlets) s"$images, ${MeshletLimits.standard}, version ${MeshletCutter.version}" else images
  }
}


object ImportSettings {
  /** 4 GB: 64 images of 4096² */
  val defaultImageBytes: Long = 4L << 30
}
