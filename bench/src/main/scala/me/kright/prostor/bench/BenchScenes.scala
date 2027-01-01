package me.kright.prostor.bench

import scala.collection.immutable.ArraySeq

/** all scenes; a new one stands in the file of those like it */
object BenchScenes {
  val all: ArraySeq[BenchScene] = StreetScenes.all ++ TownScenes.all ++ DriveScenes.all ++ CloudScenes.all ++ LampScenes.all ++ SunScenes.all ++ NightScenes.all ++ RayScenes.all ++ RayGroundScenes.all ++ SmokeScenes.all ++ PartScenes.all ++ TrackScenes.all ++ WorldScenes.all ++ IslandsScenes.all ++ LayoutScenes.all ++ CardScenes.all ++ RoadScenes.all ++ DenseScenes.all ++ GlassScenes.all ++ GroundScenes.all ++ GrassScenes.all ++ WoodScenes.all ++ WaterScenes.all ++ RegionScenes.all
  require(all.map(_.name).distinct.size == all.size, s"two scenes of one name among ${all.mkString(", ")}")

  /** @param names of scenes as they are; empty for all that have one with meshlets
   *  @return the ones with meshlets */
  def withMeshlets(names: Seq[String]): ArraySeq[BenchScene] = named(names.map(BenchScene.withMeshlets))(_.hasMeshlets)

  /** the same scene of whole meshes */
  def withoutMeshlets(scene: BenchScene): BenchScene = all.find(one => BenchScene.withMeshlets(one.name) == scene.name).get

  /** @param names empty for those that are usual */
  def named(names: Seq[String])(usual: BenchScene => Boolean): ArraySeq[BenchScene] =
    if (names.isEmpty) all.filter(usual)
    else ArraySeq.from(names.map(name => all.find(_.name == name).getOrElse(throw new IllegalArgumentException(s"no scene $name; there are ${all.mkString(", ")}"))))
}
