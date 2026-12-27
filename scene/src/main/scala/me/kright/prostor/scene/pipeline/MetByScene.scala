package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.SceneMirroring
import me.kright.prostor.vulkan.VulkanTargetFormats

import scala.collection.immutable.ArraySeq

/** What a [[ScenePipelines]] makes pipelines for: each kind for each of the formats and for all that is mirrored.
 *
 * @param hasViews whether numbers of a [[SceneView]] are asked for too
 * @param hasPicks whether a [[ScenePick]] is */
private[scene] final case class MetByScene(kinds: ArraySeq[DrawKind], formats: ArraySeq[VulkanTargetFormats], mirroring: Set[SceneMirroring], hasViews: Boolean, hasPicks: Boolean)
