package me.kright.prostor.vulkan.struct

/** The words of GLSL 4.60, 3.6, with those of Vulkan: a field cannot have the name of one. Names of functions, `length` or `distance`, it can. */
private[struct] object GlslWords {
  private val words: Set[String] = """
    const uniform buffer shared attribute varying coherent volatile restrict readonly writeonly atomic_uint layout centroid flat smooth noperspective patch sample
    invariant precise break continue do for while switch case default if else subroutine in out inout void true false discard return lowp mediump highp precision struct
    int uint bool float double vec2 vec3 vec4 ivec2 ivec3 ivec4 uvec2 uvec3 uvec4 bvec2 bvec3 bvec4 dvec2 dvec3 dvec4
    common partition active asm class union enum typedef template this resource goto inline noinline public static extern external interface long short half fixed unsigned superp
    input output hvec2 hvec3 hvec4 fvec2 fvec3 fvec4 filter sizeof cast namespace using sampler3DRect texture1D texture2D texture3D""".split("\\s+").nn.map(_.nn).toSet

  /** those of matrices, images and samplers of all kinds, `mat4x3` or `usampler2DArray` */
  private val families = "(d?mat[234](x[234])?|[iu]?(image|sampler|texture|subpassInput)(1D|2D|3D|2DRect|Cube|Buffer|2DMS)?(Array)?(Shadow)?(MS)?)".r

  def has(name: String): Boolean = words(name) || families.matches(name)
}
