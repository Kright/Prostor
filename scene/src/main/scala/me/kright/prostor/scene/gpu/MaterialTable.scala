package me.kright.prostor.scene.gpu

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.model.*
import me.kright.prostor.scene.{ImageBudget, MaterialFlag, MaterialRow, MaterialType, MaterialVariant, SceneMaterial, SceneMemory, SceneParameters, SceneSizes, given}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuSampler, GpuStruct, GpuTexture, SampledTexture}

import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq

/** The materials of a scene, a [[MaterialRow]] each, with their textures: one for an image, however many materials have it
 * and from however many files it came, by its [[TexelImage.content]]. [[add]] is for
 * any thread, [[change]] and [[remove]] for the one that changes the scene.
 *
 * @param own        types beside [[MaterialType.standard]]
 * @param anisotropy of smooth textures, cut at what the device can
 * @param imageBytes that all images may take
 * @param hasRays    whether rays may meet what has these materials */
final class MaterialTable(compiler: ShaderCompiler, sizes: SceneSizes = SceneSizes(), own: ArraySeq[MaterialType[?]] = ArraySeq.empty, anisotropy: Float = 16f,
                          imageBytes: Long = Long.MaxValue, hasRays: Boolean = false)
                         (using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val rows: GrowingBuffer[VulkanBuffer[MaterialRow]] = scope.addOrCloseScope(GrowingBuffer.of("scene/materials", sizes.materials))
  private val rowChanges = scope.addOrCloseScope(RecordChanges(rows, compiler))
  /** those of the types of one's own */
  val parameters: ArraySeq[ParameterTable[?]] = own.flatMap(parameterTable(_))
  /** for [[RecordChanges.scatter]] */
  val changes: ArraySeq[RecordChanges[?]] = rowChanges +: parameters.map(_.changes)
  val numbers: RangePool = new RangePool("scene/materials", limit = 1 << 20)

  /** whether glass has a colour here, see [[MaterialVariant.Tinted]] */
  val hasTints: Boolean = device.has(VulkanFeature.DualSourceBlend)

  val budget: ImageBudget = new ImageBudget(imageBytes)
  private val images = new SharedResources[SharedImage, SceneImage]
  /** in place of a map that is absent */
  val white: VulkanImage = scope.addOrCloseScope(new VulkanImage(VulkanImageInfo("scene/white", VulkanFormat.Rgba8, width = 1, height = 1)))
  device.uploads.writeImage(white)(_.fill(0xff.toByte))

  /** what draws the materials of this slot: the standard one if the scene does not know the name */
  def typeOf(slot: MaterialSlot | Null): MaterialType[?] = {
    val table = tableOf(slot)
    if (table == null) MaterialType.standard else table.materialType
  }

  /** @param images of the model it belongs to */
  def add(material: Material, images: ShownImages = new ShownImages): SceneMaterial = {
    val taken = new CloseableScope
    taken.closeOnFailure {
      val table = tableOf(material.slot)
      val parameters = if (table == null) null else addTo(table, material, material.slot.nn, taken)
      val textures = taken(new CloseableScope)
      val row = rowOf(material, parameters, images, textures)
      val number = numbers.take(1, taken)
      rows.reserve(number + 1)
      val uploaded = rows.write(number, 1)(GpuStruct.write[MaterialRow](row, _, offset = 0))
      new SceneMaterial(this, number, typeOf(material.slot), parameters, uploaded, taken, images, hasRays, material, textures)
    }
  }

  def change(entry: SceneMaterial, to: Material): Unit = {
    if (entry.isRemoved) throw new IllegalStateException(s"$entry is changed, and its model is closed")
    if (!java.util.Objects.equals(to.slot, entry.value.slot)) {
      refuse(entry.value, "its slot is changed: a material keeps its type, and the parameters of that are changed by themselves, see `SceneModel.parameters`")
    }
    rewrite(entry, to)
  }

  /** Its [[ShownImages]] are others. */
  def refresh(entry: SceneMaterial): Unit = rewrite(entry, entry.value)

  /** for a map that a material will have after a [[refresh]] */
  def takeImage(image: TexelImage, taken: CloseableScope): VulkanImage = {
    val key = SharedImage.of(image)
    val found = images.take(key)(load(image))
    taken.onClose(images.give(key))
    found.image
  }

  /** how many maps of materials have the image with so many levels, those of [[SceneLevels]] that wait too */
  def usersOf(content: String, levelCount: Int): Int = images.usersOf(SharedImage(content, levelCount))

  /** No object has it any more. One that was never changed is given back on any thread. */
  def remove(entry: SceneMaterial): Unit = {
    if (entry.isChanged) rowChanges.forget(entry.number)
    val own = entry.parameters
    if (own != null) own.table.remove(own)
    entry.textures.close()
    entry.taken.close()
    entry.isRemoved = true
  }

  def memory: ArraySeq[SceneMemory] = {
    (rows.memory(numbers.taken) +: parameters.map(_.memory)) ++
      (white +: images.values.map(_.image)).map(image => SceneMemory(image.label, used = image.whole.bytes, image.allocatedBytes))
  }

  override def close(): Unit = {
    images.values.foreach(_.close())
    scope.close()
  }

  private def rewrite(entry: SceneMaterial, to: Material): Unit = {
    val textures = new CloseableScope
    textures.closeOnFailure(rowChanges(entry.number) = rowOf(to, entry.parameters, entry.images, textures))
    entry.textures.close()
    entry.textures = textures
    entry.currentValue = to
    entry.isChanged = true
  }

  private def parameterTable[P](materialType: MaterialType[P]): Option[ParameterTable[P]] = {
    val parameters = materialType.parameters
    if (parameters == null) None else Some(scope.addOrCloseScope(new ParameterTable(this, materialType, parameters, compiler, sizes.materials)))
  }

  private def tableOf(slot: MaterialSlot | Null): ParameterTable[?] | Null = {
    if (slot == null) null else parameters.find(_.materialType.name == slot.name).orNull
  }

  private def addTo(table: ParameterTable[?], material: Material, slot: MaterialSlot, taken: CloseableScope): SceneParameters[?] = {
    def mapOf(name: String): GpuTexture = slot.maps.get(name) match {
      case Some(map) => SampledTexture(takeImage(preparedImage(material, name, map.texture), taken).whole.texture, samplerOf(map.texture))
      case None => throw new NoSuchElementException(s"no map '$name', there are: ${slot.maps.keys.mkString(", ")}")
    }

    table.add(material, slot, mapOf, taken)
  }

  /** @param textures gets those it takes */
  private def rowOf(material: Material, own: SceneParameters[?] | Null, shown: ShownImages, textures: CloseableScope): MaterialRow = {
    import material.{baseColorMap, emissionMap, normalMap, surfaceMap, uv}
    requirePacked(material)

    def mapOf(name: String, texture: Texture | Null): GpuTexture = {
      if (texture == null) white.whole.texture else takeImage(shown.of(preparedImage(material, name, texture)), textures).whole.texture
    }

    val threshold = material.state match {
      case MaterialState.CutOut(threshold) => threshold
      case MaterialState.Opaque | MaterialState.Blended | MaterialState.Marking(_) => 0.0
    }
    val cos = Math.cos(uv.rotation)
    val sin = Math.sin(uv.rotation)
    MaterialRow(
      uvX = Pga3dVector(cos * uv.scale.u, -sin * uv.scale.v, uv.offset.u),
      opacity = if (material.state == MaterialState.Opaque) 1f else material.opacity.toFloat,
      uvY = Pga3dVector(sin * uv.scale.u, cos * uv.scale.v, uv.offset.v),
      threshold = threshold.toFloat,
      baseColorMap = mapOf("baseColorMap", baseColorMap),
      samplers = MaterialRow.samplers(samplerOf(baseColorMap), samplerOf(normalMap), samplerOf(surfaceMap), samplerOf(emissionMap)),
      own = if (own == null) 0 else own.number,
      flags = flagsOf(material),
      baseColor = material.baseColor,
      metallic = material.metallic.toFloat,
      emission = material.emission,
      roughness = material.roughness.toFloat,
      normalMap = mapOf("normalMap", normalMap),
      surfaceMap = mapOf("surfaceMap", surfaceMap),
      emissionMap = mapOf("emissionMap", emissionMap),
      through = if (MaterialVariant.of(material) == MaterialVariant.Thin) MaterialRow.ofThin(material.diffuseTransmission, material.diffuseTransmissionColor) else MaterialRow.ofGlass(material.transmission))
  }


  private def flagsOf(material: Material): Int = {
    def flag(flag: MaterialFlag, isSet: Boolean): Int = if (isSet) flag.bit else 0

    flag(MaterialFlag.CutOut, material.state.isInstanceOf[MaterialState.CutOut]) |
      flag(MaterialFlag.Blended, material.state == MaterialState.Blended || material.state.isInstanceOf[MaterialState.Marking]) |
      flag(MaterialFlag.DoubleSided, material.doubleSided) |
      flag(MaterialFlag.BaseColorMap, material.baseColorMap != null) |
      flag(MaterialFlag.NormalMap, material.normalMap != null) |
      flag(MaterialFlag.SurfaceMap, material.surfaceMap != null) |
      flag(MaterialFlag.EmissionMap, material.emissionMap != null) |
      flag(MaterialFlag.Thin, MaterialVariant.of(material) == MaterialVariant.Thin) |
      MaterialRow.specular(Math.round(material.specular * 255).toInt) |
      MaterialRow.diffuseRoughness(Math.round(material.diffuseRoughness * 255).toInt)
  }

  private def samplerOf(texture: Texture | Null): GpuSampler = {
    if (texture == null) device.samplers(VulkanSamplerInfo())
    else device.samplers(VulkanSamplerInfo(
      filter = if (texture.smooth) VulkanFilter.Trilinear else VulkanFilter.Nearest,
      wrapU = wrapOf(texture.wrapU),
      wrapV = wrapOf(texture.wrapV),
      anisotropy = if (texture.smooth) anisotropy else 1f))
  }

  private def wrapOf(wrap: Wrap): VulkanWrap = wrap match {
    case Wrap.Repeat => VulkanWrap.Repeat
    case Wrap.Clamp => VulkanWrap.ClampToEdge
    case Wrap.Mirror => VulkanWrap.Mirror
  }

  private def preparedImage(material: Material, map: String, texture: Texture): TexelImage = texture.image match {
    case prepared: TexelImage => prepared
    case source: SourceImage => refuse(material, s"its $map '${source.name}' is not prepared: ModelImport.prepare of prostor-import comes before a scene")
  }

  /** what the import leaves in the texels and a row has no place for */
  private def requirePacked(material: Material): Unit = {
    if (material.occlusionMap != null) refuse(material, "it has an occlusionMap: prostor-import packs it into the surfaceMap")
    if (material.normalMap != null && material.normalScale != 1) {
      refuse(material, s"its normalScale is ${material.normalScale}: a prepared normal map has it in its texels")
    }
  }

  private def refuse(material: Material, why: String): Nothing = throw new IllegalArgumentException(s"material '${material.name}': $why")

  private def load(image: TexelImage): SceneImage = {
    if (image.format != TexelFormat.Rgba8 && !device.has(VulkanFeature.TextureCompressionBc)) {
      throw new IllegalArgumentException(s"$image is ${image.format} and $device has no such images: ModelImport.prepare takes `ImportSettings(compress = false)` for it")
    }
    val name = s"image '${image.name}'"
    // before memory is asked for: it is a little more than this
    budget.requireRoom(name, image.levels.map(_.byteSize).sum)
    val loading = new CloseableScope
    loading.closeOnFailure {
      val info = VulkanImageInfo(MaterialTable.labelOf(image), MaterialTable.formatOf(image), image.width, image.height, mipLevels = image.levels.size)
      val made = loading(new SceneImage(name, info, budget))
      for (mip <- image.levels.indices) {
        device.uploads.awaitRoom(made.image.levelBytes(mip)) {
          device.uploads.writeImage(made.image, mip)(_.copyFrom(image.levels(mip)))
        }
      }
      made
    }
  }
}


object MaterialTable {
  /** the type of materials without one of their own */
  val standard = "standard"

  private def labelOf(image: TexelImage): String = {
    ("textures" +: image.name.split('/').filter(_.nonEmpty)).mkString("/")
  }

  private def formatOf(image: TexelImage): VulkanFormat = image.format match {
    case TexelFormat.Rgba8 => if (image.srgb) VulkanFormat.Rgba8Srgb else VulkanFormat.Rgba8
    case TexelFormat.Bc1 => if (image.srgb) VulkanFormat.Bc1Srgb else VulkanFormat.Bc1
    case TexelFormat.Bc2 => if (image.srgb) VulkanFormat.Bc2Srgb else VulkanFormat.Bc2
    case TexelFormat.Bc3 => if (image.srgb) VulkanFormat.Bc3Srgb else VulkanFormat.Bc3
    case TexelFormat.Bc7 => if (image.srgb) VulkanFormat.Bc7Srgb else VulkanFormat.Bc7
    case TexelFormat.Bc5 =>
      require(!image.srgb, s"$image: Bc5 holds two numbers, no colour of sRGB")
      VulkanFormat.Bc5
  }
}
