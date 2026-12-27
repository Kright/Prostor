package me.kright.prostor.scene

import me.kright.prostor.view.GpuView
import me.kright.prostor.scene.cull.DrawnObject
import me.kright.prostor.scene.gpu.{ObjectExtra, ObjectPlace}
import me.kright.prostor.vulkan.struct.*

/** What all shaders of [[MaterialPipelines]] take. `gl_InstanceIndex` is a place in `drawn`, `gl_VertexIndex` one in `positions` and
 * `surfaces`.
 *
 * @param own       the parameters of the [[MaterialType]] that is drawn; the standard one has none and gets any address, for a push refuses 0
 * @param sky       written by the `Environment` the shaders are compiled with
 * @param light     of the [[SceneLighting]] the shaders are compiled with
 * @param reflections [[SceneSelection.reflections]]; in the shaders of a [[SceneView]], which mirror nothing, a [[SceneViewData]]
 * @param samples   of a pixel of the target
 * @param repeating a smooth sampler, for an image that a type of one's own reads and that is no map of its slot */
final case class ScenePush(views: GpuAddress[GpuView],
                           drawn: GpuAddress[DrawnObject],
                           places: GpuAddress[ObjectPlace],
                           extras: GpuAddress[ObjectExtra],
                           positions: GpuAddress[VertexPosition],
                           surfaces: GpuAddress[VertexSurface],
                           colors: GpuAddress[VertexColor],
                           materials: GpuAddress[MaterialRow],
                           own: GpuUntypedAddress,
                           sky: GpuUntypedAddress,
                           lights: GpuAddress[SceneLight],
                           light: GpuUntypedAddress,
                           reflections: GpuUntypedAddress,
                           lightCount: Int,
                           samples: Int,
                           repeating: GpuSampler,
                           pad: Pad[4] = Pad()) derives GpuStruct
