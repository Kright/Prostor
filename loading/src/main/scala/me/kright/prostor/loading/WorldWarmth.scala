package me.kright.prostor.loading

import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.{Material, Model, Placement, SolidMesh}
import me.kright.prostor.scene.Scene
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.Arena
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The first model that comes, gets finer and goes makes Java load all the code of it, several milliseconds in one frame. A small one does so before the first frame. */
private[prostor] object WorldWarmth {
  /** Leaves nothing in the scene. */
  def warm(scene: Scene, executor: Executor)(using VulkanDevice): Unit = Using.resource(Arena.ofShared()) { memory =>
    given Arena = memory
    val model = ModelImport.prepare(Model(SolidMesh.cone("warmth", radius = 0.1, toRadius = 0.05, y = 0, toY = 0.1, sides = 4), Material("warmth")), executor, ImportSettings(compress = false))
    val meshes = model.root.parts.map(part => (of = part.mesh, now = part.mesh))
    Using.resource(scene.load(model)) { loaded =>
      val node = scene.add(loaded, Placement.id)
      scene.change(scene.loadLevels(loaded, meshes, images = ArraySeq.empty))
      scene.remove(node)
    }
  }
}
