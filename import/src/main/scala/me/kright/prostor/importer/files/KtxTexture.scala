package me.kright.prostor.importer.files

import me.kright.prostor.model.{TexelFormat, TexelImage}
import me.kright.prostor.natives.{KtxNatives, LwjglNatives}
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.ktx.KTX
import org.lwjgl.util.ktx.KTX.*
import org.lwjgl.util.ktx.{ktxBasisParams, ktxTexture2, ktxTextureCreateInfo}

import java.lang.foreign.MemorySegment
import java.nio.file.Path
import scala.util.Using

/** A texture of libktx, in memory of its own. It is made of our texels only: libktx crashes on spoilt files, [[Ktx2Reader]] reads those. */
final class KtxTexture(val width: Int, val height: Int, format: TexelFormat, srgb: Boolean, val levelCount: Int) extends AutoCloseable {
  val handle: ktxTexture2 = KtxTexture.create(width, height, Ktx2Format.of(format, srgb), levelCount)
  private var open = true

  /** The memory of libktx itself, to be read and written until `close` or `compressToBc7`. */
  def level(index: Int): MemorySegment =
    Using.resource(MemoryStack.stackPush().nn) { stack =>
      val offset = stack.mallocPointer(1).nn
      KtxTexture.check("find a level", nktxTexture2_GetImageOffset(handle.address, index, 0, 0, offset.address))
      MemorySegment.ofAddress(nktxTexture_GetData(handle.address) + offset.get(0)).nn
        .reinterpret(nktxTexture2_GetImageSize(handle.address, index)).nn
    }

  /** By way of UASTC, on this thread. */
  def compressToBc7(): Unit = {
    Using.resource(MemoryStack.stackPush().nn) { stack =>
      val parameters = ktxBasisParams.calloc(stack).nn
        .structSize(ktxBasisParams.SIZEOF)
        .codec(KTX_BASIS_CODEC_UASTC_LDR_4x4)
        .uastcFlags(KTX_PACK_UASTC_LEVEL_FASTEST)
        .threadCount(1)
      KtxTexture.check("compress to UASTC", ktxTexture2_CompressBasisEx(handle, parameters))
    }
    KtxTexture.check("turn UASTC into BC7", ktxTexture2_TranscodeBasis(handle, KTX_TTF_BC7_RGBA, 0))
  }

  /** beside the texels, for [[Ktx2Reader.text]] */
  def addText(key: String, text: String): Unit =
    Using.resource(MemoryStack.stackPush().nn) { stack =>
      KtxTexture.check(s"add the text '$key'", ktxHashList_AddKVPair(handle.address + ktxTexture2.KVDATAHEAD, key, stack.UTF8(text, false).nn))
    }

  def write(file: Path): Unit =
    Using.resource(MemoryStack.stackPush().nn) { stack =>
      KtxTexture.check(s"write $file", ktxTexture2_WriteToNamedFile(handle, stack.UTF8(file.toString).nn))
    }

  def close(): Unit = {
    if (open) {
      open = false
      ktxTexture2_Destroy(handle)
    }
  }
}

object KtxTexture {
  def loadNatives(): Unit = LwjglNatives.load("lwjgl-ktx", classOf[KTX], ours = KtxNatives.artifact)

  /** @param texts by their keys, see [[KtxTexture.addText]] */
  def write(image: TexelImage, file: Path, texts: Map[String, String] = Map.empty): Unit =
    Using.resource(KtxTexture(image.width, image.height, image.format, image.srgb, image.levels.size)) { texture =>
      for (i <- image.levels.indices) texture.level(i).copyFrom(image.levels(i))
      texts.foreach(texture.addText(_, _))
      texture.write(file)
    }

  private def create(width: Int, height: Int, vkFormat: Int, levelCount: Int): ktxTexture2 = {
    loadNatives()
    Using.resource(MemoryStack.stackPush().nn) { stack =>
      val info = ktxTextureCreateInfo.calloc(stack).nn
        .vkFormat(vkFormat)
        .baseWidth(width)
        .baseHeight(height)
        .baseDepth(1)
        .numDimensions(2)
        .numLevels(levelCount)
        .numLayers(1)
        .numFaces(1)
      val created = stack.mallocPointer(1).nn
      check("make a texture", ktxTexture2_Create(info, KTX_TEXTURE_CREATE_ALLOC_STORAGE, created))
      ktxTexture2.create(created.get(0)).nn
    }
  }

  private def check(action: String, code: Int): Unit =
    if (code != KTX_SUCCESS) {
      throw IllegalStateException(s"libktx could not $action: ${ktxErrorString(code)}")
    }
}
