package me.kright.prostor.vulkan.struct

import org.lwjgl.system.MemoryStack
import org.lwjgl.util.shaderc.Shaderc.*
import org.lwjgl.util.spvc.Spv.{SpvDecorationArrayStride, SpvStorageClassPhysicalStorageBuffer}
import org.lwjgl.util.spvc.Spvc.*
import org.lwjgl.util.spvc.SpvcReflectedResource

import java.nio.{ByteBuffer, ByteOrder, IntBuffer}

/** What shaderc makes of a structure in a std430 buffer, told by SPIRV-Cross. */
final class SpirvStructs extends AutoCloseable {
  private val shaderc = shaderc_compiler_initialize()
  private val options = shaderc_compile_options_initialize()
  shaderc_compile_options_set_target_env(options, shaderc_target_env_vulkan, shaderc_env_version_vulkan_1_3)

  override def close(): Unit = {
    shaderc_compile_options_release(options)
    shaderc_compiler_release(shaderc)
  }

  def reflect(glsl: String, name: String): SpirvStruct = {
    val stack = MemoryStack.stackPush().nn
    val out = stack.mallocPointer(1).nn
    require(spvc_context_create(out) == SPVC_SUCCESS)
    val context = out.get(0)
    try {
      def check(result: Int): Unit = assert(result == SPVC_SUCCESS, spvc_context_get_last_error_string(context))

      val words = compile(shaderOf(glsl, name))
      check(spvc_context_parse_spirv(context, words, words.remaining().toLong, out))
      check(spvc_context_create_compiler(context, SPVC_BACKEND_NONE, out.get(0), SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, out))
      val compiler = out.get(0)
      check(spvc_compiler_create_shader_resources(compiler, out))
      val count = stack.mallocPointer(1).nn
      check(spvc_resources_get_resource_list_for_type(out.get(0), SPVC_RESOURCE_TYPE_STORAGE_BUFFER, out, count))
      val block = SpvcReflectedResource.create(out.get(0), count.get(0).toInt).get(0).nn.base_type_id()
      val rows = spvc_type_get_member_type(spvc_compiler_get_type_handle(compiler, block), 0)
      val struct = spvc_type_get_base_type_id(spvc_compiler_get_type_handle(compiler, rows))
      SpirvStruct(spvc_compiler_get_decoration(compiler, rows, SpvDecorationArrayStride), fields(compiler, struct, "", 0, stack))
    } finally {
      spvc_context_destroy(context)
      stack.close()
    }
  }

  /** the numbers of `OpCapability` a compute shader asks for */
  def capabilities(shader: String): Set[Int] = {
    val opCapability = 17
    val headerWords = 5
    val words = compile(shader)
    Iterator.iterate(headerWords)(_ + 2).takeWhile(i => (words.get(i) & 0xffff) == opCapability).map(i => words.get(i + 1)).toSet
  }

  private def shaderOf(glsl: String, name: String): String = {
    s"""#version 460
       |layout(local_size_x = 1) in;
       |$glsl
       |layout(std430, binding = 0) buffer Rows { $name rows[]; };
       |void main() { rows[0] = rows[1]; }
       |""".stripMargin
  }

  private def fields(compiler: Long, structType: Int, prefix: String, start: Int, stack: MemoryStack): Seq[SpirvField] = {
    val struct = spvc_compiler_get_type_handle(compiler, structType)
    val word = stack.mallocInt(1).nn
    (0 until spvc_type_get_num_member_types(struct)).flatMap { i =>
      val memberType = spvc_type_get_member_type(struct, i)
      val handle = spvc_compiler_get_type_handle(compiler, memberType)
      val path = prefix + spvc_compiler_get_member_name(compiler, structType, i)
      require(spvc_compiler_type_struct_member_offset(compiler, struct, i, word) == SPVC_SUCCESS)
      val offset = start + word.get(0)
      if (spvc_type_get_columns(handle) > 1) {
        require(spvc_compiler_type_struct_member_matrix_stride(compiler, struct, i, word) == SPVC_SUCCESS)
        assert(word.get(0) == 16, s"the step between the columns of $path")
      }
      // the outermost dimension is the last one of SPIRV-Cross
      val dimensions = (spvc_type_get_num_array_dimensions(handle) - 1 to 0 by -1).map(spvc_type_get_array_dimension(handle, _))
      val stride = if (dimensions.isEmpty) 0 else spvc_compiler_get_decoration(compiler, memberType, SpvDecorationArrayStride)
      val isAddress = spvc_type_get_storage_class(handle) == SpvStorageClassPhysicalStorageBuffer
      val isStruct = spvc_type_get_basetype(handle) == SPVC_BASETYPE_STRUCT && !isAddress
      val base = if (isStruct || isAddress) String.valueOf(spvc_compiler_get_name(compiler, spvc_type_get_base_type_id(handle))) else glslName(handle)
      val inner = if (isStruct) fields(compiler, spvc_type_get_base_type_id(handle), path + ".", offset, stack) else Seq.empty
      SpirvField(path, base + dimensions.map(n => s"[$n]").mkString, offset, stride) +: inner
    }
  }

  private def glslName(handle: Long): String = {
    val rows = spvc_type_get_vector_size(handle)
    val columns = spvc_type_get_columns(handle)
    val (scalar, vector) = spvc_type_get_basetype(handle) match {
      case SPVC_BASETYPE_FP32 => ("float", "vec")
      case SPVC_BASETYPE_INT32 => ("int", "ivec")
      case SPVC_BASETYPE_UINT32 => ("uint", "uvec")
    }
    if (columns == 4 && rows == 4) "mat4"
    else if (columns > 1) s"mat${columns}x$rows"
    else if (rows > 1) s"$vector$rows"
    else scalar
  }

  def compile(source: String): IntBuffer = {
    val result = shaderc_compile_into_spv(shaderc, source, shaderc_compute_shader, "struct", "main", options)
    try {
      require(shaderc_result_get_compilation_status(result) == shaderc_compilation_status_success,
        s"${shaderc_result_get_error_message(result)}\n$source")
      val bytes = shaderc_result_get_bytes(result).nn
      ByteBuffer.allocateDirect(bytes.remaining()).nn.order(ByteOrder.nativeOrder()).nn.put(bytes).nn.flip().nn.asIntBuffer().nn
    } finally shaderc_result_release(result)
  }
}
