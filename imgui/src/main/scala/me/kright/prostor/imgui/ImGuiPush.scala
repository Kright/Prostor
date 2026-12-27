package me.kright.prostor.imgui

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuSampler, GpuStruct, GpuTexture}

/** One command of ImGui.
 *
 * @param indices  two of 16 bits in each
 * @param width    of the display, in pixels
 * @param left     with the three after it: what is outside of them is not drawn
 * @param isLinear 1 for a picture that the sampler has decoded
 * @param signal   the `ordinal` of what the pass holds
 * @param paper    how bright white is there */
private[imgui] final case class ImGuiPush(vertices: GpuAddress[ImGuiVertex], indices: GpuAddress[Int],
                                          width: Float, height: Float,
                                          left: Float, top: Float, right: Float, bottom: Float,
                                          firstVertex: Int, picture: GpuTexture, clamped: GpuSampler, isLinear: Int,
                                          signal: Int, paper: Float) derives GpuStruct
