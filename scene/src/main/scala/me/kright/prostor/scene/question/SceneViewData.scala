package me.kright.prostor.scene.question

import me.kright.prostor.view.HdrPicture
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{LodVersion, SceneView}
import me.kright.prostor.scene.cull.ChosenVersion
import me.kright.prostor.scene.gpu.ObjectLod
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress, Pad}

import scala.collection.immutable.ArraySeq

/** What `view.frag` reads of a list beside what all shaders of a scene do.
 *
 * @param lods        good if `hasLods` is not 0
 * @param reflections of the list, any address if it is not traced
 * @param view        the `ordinal` of a [[SceneView]] */
private[scene] final case class SceneViewData(chosen: GpuAddress[ChosenVersion], versions: GpuAddress[LodVersion], lods: GpuAddress[ObjectLod], reflections: GpuUntypedAddress,
                                              view: Int, isTraced: Int, hasLods: Int, pad: Pad[4] = Pad()) derives GpuStruct


private[scene] object SceneViewData {
  private val names = SceneView.values.map(view => s"view$view")

  val glsl: GlslPiece = new GlslPiece("scene_view", ArraySeq(GpuStruct[SceneViewData]),
    s"""// gives: SceneViewData sceneViewAt(uvec2 address); ${names.map(name => s"const int $name").mkString("; ")}; const float pictureWhite
       |layout(buffer_reference, std430, buffer_reference_align = 8) readonly buffer SceneViewDataAt { SceneViewData at; };
       |SceneViewData sceneViewAt(uvec2 address) { return SceneViewDataAt(address).at; }
       |// of a texel of `HdrPicture`
       |const float pictureWhite = ${HdrPicture.white};
       |""".stripMargin + names.zipWithIndex.map((name, i) => s"const int $name = $i;\n").mkString)
}
