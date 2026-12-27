package me.kright.prostor.imgui

import me.kright.prostor.vulkan.struct.{GpuStruct, UInt}

/** `ImDrawVert`: a place in pixels from the top left, a place in the texture, four bytes of an encoded colour */
private[imgui] final case class ImGuiVertex(x: Float, y: Float, u: Float, v: Float, color: UInt) derives GpuStruct
