package me.kright.prostor.loading

import me.kright.prostor.importer.{ImageCache, ImportSettings, ModelImport}
import me.kright.prostor.model.{Material, Mesh, MeshUse, Model, TexelImage, Texture}
import me.kright.prostor.scene.{GeometrySize, Scene, SceneModel}

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** A model that a program makes: whole at any grain. */
private[loading] final class MadeModel(make: Arena ?=> Model, settings: ImportSettings, images: ImageCache | Null, scene: Scene, executor: Executor) extends StreamedModel {
  private var made: SceneModel | Null = null
  private var isShown = false
  private var isClosed = false

  override def model: SceneModel | Null = synchronized(if (isShown) made else null)

  override def sizeAt(grain: Double): StreamedSize | Null = {
    val known = synchronized(made)
    if (known == null) null else MadeModel.sizeOf(known.model, scene)
  }

  /** nobody knows before it is made */
  override def costOf(grain: Double): LevelCost = LevelCost(SceneSize.zero, SceneSize.zero)

  override def prepare(grain: Double): Boolean = synchronized(made) != null || {
    val loaded = Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      scene.load(ModelImport.prepare(make, executor, settings, images))
    }
    synchronized {
      if (isClosed) loaded.discard() else made = loaded
      !isClosed
    }
  }

  override def show(): Boolean = synchronized {
    val isNew = made != null && !isShown
    if (isNew) isShown = true
    isNew
  }

  override def close(): Unit = synchronized {
    if (!isClosed) {
      isClosed = true
      val known = made
      if (known != null) {
        if (isShown) known.close() else known.discard()
      }
    }
  }
}


private object MadeModel {
  private def sizeOf(model: Model, scene: Scene): StreamedSize = {
    val meshes = mutable.LinkedHashSet[Mesh]()
    val materials = mutable.LinkedHashSet[Material]()
    var objects = 0

    model.visit { (_, node, part) =>
      if (part.use == MeshUse.Drawn) {
        meshes += part.mesh
        materials += part.material
        objects += (if (node.copies == null) 1 else node.copies.size)
      }
    }
    StreamedSize(meshes.iterator.map(scene.geometry.sizeOf).foldLeft(GeometrySize.zero)(_ + _), imagesOf(materials), materials.size, objects)
  }

  private def imagesOf(materials: collection.Set[Material]): ArraySeq[StreamedImage] = {
    val textures = materials.iterator.flatMap { material =>
      val slot = material.slot
      Iterator(material.baseColorMap, material.normalMap, material.surfaceMap, material.emissionMap) ++ (if (slot == null) Iterator.empty else slot.maps.valuesIterator.map(_.texture))
    }
    val images = textures.flatMap(MadeModel.imageOf)
    images.map(image => StreamedImage(ImageCache.contentOf(image), image.levels.size, image.levels.map(_.byteSize).sum)).distinct.to(ArraySeq)
  }

  private def imageOf(texture: Texture | Null): Option[TexelImage] = if (texture == null) None else texture.image match {
    case image: TexelImage => Some(image)
    case _ => None
  }
}
