package me.kright.prostor.raytracing

import me.kright.gametools.pga3d.Pga3dTranslator
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestShapes

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq

/** eight balls of a mesh each, with coarser versions */
object TestCars {
  /** @param seed another one has other meshes */
  def model(material: Material, seed: Int)(using Arena): Model = {
    val balls = for (i <- 0 until 8) yield {
      val ball = TestShapes.sphere(rings = 20 + 2 * seed)
      MeshPart(ball.transformed(Placement.at(0.7 * (i % 2), 0.7 * (i / 4), 0.8 * (i / 2 % 2), scale = 0.3 + 0.01 * i).toMatrix), material)
    }
    ModelImport.prepare(new Model(Node(s"car $seed", parts = balls.to(ArraySeq)), ArraySeq.empty), ForkJoinPool.commonPool, ImportSettings(compress = false))
  }
}
