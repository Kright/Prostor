package me.kright.prostor.bench

import me.kright.prostor.importer.TestFolders
import me.kright.prostor.scene.TestStreet

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** What takes long to prepare and is the same for all scenes of a run. Any thread.
 *
 * @param hasMeshlets whether meshes are cut into pieces */
final class BenchModels(hasMeshlets: Boolean = false) extends AutoCloseable {
  /** for what lives as long as the run */
  val arena: Arena = Arena.ofShared()

  lazy val street: TestStreet = new TestStreet(compress = true, BenchModels.folder, hasMeshlets)(using arena)
  /** a cache for worlds that come and go, which are made of files: empty at first, so nothing of another tree is in it, and gone with this */
  val cache: Path = Files.createTempDirectory("prostor-bench").nn
  private var madeCut: BenchModels | Null = null

  /** for scenes with meshlets, made when the first of them asks */
  def cut: BenchModels = synchronized {
    if (madeCut == null) madeCut = new BenchModels(hasMeshlets = true)
    madeCut.nn
  }

  override def close(): Unit = {
    val made = synchronized(madeCut)
    if (made != null) made.close()
    arena.close()
    TestFolders.delete(cache)
  }
}


object BenchModels {
  /** from the root of the project */
  val folder: Path = Path.of(".tools/models")

  /** a scene without some of its models would be another one */
  def requireFiles(): Unit = {
    val missing = ArraySeq("Lantern", "ToyCar", "FlightHelmet", "coast_rocks_02", "island_tree_01", "AlphaBlendModeTest", "NormalTangentMirrorTest", "TextureTransformTest",
      "TransmissionTest", "NegativeScaleTest").filterNot(name => Files.isDirectory(folder.resolve(name)))
    if (missing.nonEmpty) throw new IllegalStateException(s"no ${missing.mkString(", ")} in ${folder.toAbsolutePath}: run tools/models")
  }
}
