package me.kright.prostor.gltf

import me.kright.prostor.model.ModelException

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.concurrent.ConcurrentHashMap
import java.util.stream.IntStream
import scala.util.{Random, Using}

class GltfFuzzSuite extends GltfSuite {
  private val tokens = Vector("null", "-1", "0", "1", "1e999", "2147483647", "4294967296", "9223372036854775807", "[]", "{}", "\"\"", "true", "[[", "0.5")

  /** a small file with everything that is read */
  private def everything(): GltfBuilder = {
    val builder = GltfBuilder()
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0))
    builder.accessor("VEC3", ComponentType.Byte, Array.fill(4)(Array(0.0, 0.0, 127.0)).flatten, normalized = true, stride = Some(4))
    builder.accessor("VEC4", ComponentType.Short, Array.fill(4)(Array(32767.0, 0, 0, 32767)).flatten, normalized = true)
    builder.accessor("VEC2", ComponentType.UnsignedShort, Array(0, 0, 1, 0, 0, 1, 1, 1))
    builder.accessor("VEC3", ComponentType.UnsignedByte, Array.fill(12)(200.0), normalized = true, stride = Some(4))
    builder.accessor("SCALAR", ComponentType.UnsignedByte, Array(0, 1, 2, 2, 1, 3))
    val indices = builder.view(Array[Byte](1))
    val values = builder.view(new Array[Byte](12))
    builder.declare(s""""componentType":5126,"count":4,"type":"VEC3","sparse":{"count":1,"indices":{"bufferView":$indices,"componentType":5121},""" +
      s""""values":{"bufferView":$values}}""")
    builder.accessor("VEC4", ComponentType.Float, Array(0, 0, 0, 1, 1, 0, 0, 0, 0, 0.6, 0, 0.8, 0, 0, 0, 1))
    builder.accessor("VEC3", ComponentType.Float, Array(1, 1, 1, 2, 2, 2, -1, 1, 1, 1, 2, 3))
    builder.view(Array(0x89, 'P', 'N', 'G').map(_.toByte))
    builder
  }

  private val rest =
    """"extensionsUsed":["KHR_xmp"],"extensionsRequired":["KHR_texture_transform"],"scene":0,"scenes":[{"nodes":[0,1]},{"name":"spare"}],
      |"nodes":[{"name":"a","mesh":0,"children":[2],"rotation":[0,0.6,0,0.8],"scale":[1,2,-3]},
      |{"mesh":0,"translation":[1,2,3],"extensions":{"EXT_mesh_gpu_instancing":{"attributes":{"TRANSLATION":6,"ROTATION":7,"SCALE":8}}}},
      |{"mesh":1,"matrix":[1,0,0,0,1,1,0,0,0,0,1,0,5,6,7,1],"extras":{"prostor_use":"collision"}}],
      |"meshes":[{"name":"m","primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"TANGENT":2,"TEXCOORD_0":3,"COLOR_0":4},"indices":5,"material":0}]},
      |{"primitives":[{"mode":5,"attributes":{"POSITION":6}},{"mode":6,"attributes":{"POSITION":0},"indices":5}]}],
      |"materials":[{"name":"p","alphaMode":"MASK","alphaCutoff":0.5,"emissiveFactor":[1,1,1],"doubleSided":true,
      |"pbrMetallicRoughness":{"baseColorFactor":[1,1,1,1],"baseColorTexture":{"index":0},"metallicFactor":0.5,"roughnessFactor":0.5},
      |"normalTexture":{"index":0,"scale":0.5,"texCoord":0,"extensions":{"KHR_texture_transform":{"offset":[0,1],"rotation":1,"scale":[2,2]}}},
      |"extensions":{"KHR_materials_emissive_strength":{"emissiveStrength":5},"KHR_materials_transmission":{"transmissionFactor":1}},
      |"extras":{"prostor_material":"x","n":1}}],"textures":[{"source":0,"sampler":0}],"samplers":[{"wrapS":33071,"magFilter":9728}],
      |"images":[{"bufferView":10}]""".stripMargin

  /** one to three changed bytes, lost pieces, doubled pieces, or an end cut off */
  private def spoiltBytes(file: Array[Byte], random: Random): Array[Byte] =
    (0 to random.nextInt(3)).foldLeft(file) { (bytes, _) =>
      val at = random.nextInt(bytes.length + 1)
      val length = random.nextInt(20)
      random.nextInt(6) match {
        case 0 => bytes.take(at)
        case 1 => bytes.patch(at, Array.empty[Byte], length)
        case 2 => bytes.patch(at, bytes.slice(at, at + length), 0)
        case _ => bytes.patch(at, Array(random.nextInt(256).toByte), 1)
      }
    }

  /** one to three values of the JSON replaced, the container stays whole */
  private def spoiltValues(glb: Array[Byte], random: Random): Array[Byte] = {
    val container = GltfContainer.split(MemorySegment.ofArray(glb), GltfPlace("whole"))
    val json = (0 to random.nextInt(3)).foldLeft(String(container.json, UTF_8)) { (text, _) =>
      val values = GltfFuzzSuite.value.findAllMatchIn(text).toVector
      val chosen = values(random.nextInt(values.size))
      val number = random.nextInt(12).toString
      text.take(chosen.start) + (if (random.nextBoolean()) number else tokens(random.nextInt(tokens.size))) + text.drop(chosen.end)
    }
    GltfBuilder.glb(json, container.binary.get.toArray(JAVA_BYTE))
  }

  test("20 000 spoilt files give a model or a ModelException, and nothing else, each in less than 2 s") {
    val khronos = Vector("BoxVertexColors", "SimpleInstancing").map(name => Files.readAllBytes(Path.of(s"src/test/resources/khronos/$name.glb")))
    val whole = Vector(everything().glb(rest), everything().glb(rest)) ++ khronos
    whole.foreach(read(_))

    val outcomes = ConcurrentHashMap[String, Integer]()
    val problems = ConcurrentHashMap.newKeySet[String]()
    val failures = ConcurrentHashMap.newKeySet[String]()
    IntStream.range(0, 20_000).parallel().forEach { i =>
      val file = {
        val random = Random(42_000_000L + i)
        val chosen = whole(i % whole.size)
        write(s"$i.glb", if (random.nextInt(4) == 0) spoiltBytes(chosen, random) else spoiltValues(chosen, random))
      }
      val start = System.nanoTime
      val outcome =
        try {
          Using.resource(Arena.ofShared())(memory => GltfReader.read(file, maxBytes = 1L << 24)(using memory))
          "model"
        } catch {
          case e: ModelException =>
            problems.add(e.problem.replaceAll("[0-9.E+-]+", "#"))
            "refused"
          case e: Throwable =>
            failures.add(s"$i: $e at ${e.getStackTrace.take(4).mkString(", ")}")
            "failed"
        }
      val seconds = (System.nanoTime - start) * 1e-9
      if (seconds > 2) failures.add(s"$i: $seconds s")
      outcomes.merge(outcome, 1, (a, b) => a + b)
      Files.delete(file)
    }
    info(s"$outcomes, ${problems.size} different problems")
    assert(failures.isEmpty, failures.toArray.take(10).mkString("\n", "\n", ""))
    assert(outcomes.get("model") > 1000 && outcomes.get("refused") > 1000 && problems.size > 100)
  }
}

object GltfFuzzSuite {
  /** a number, a word or a string that is no name of a field */
  private val value = "-?[0-9][0-9.]*(?=[^\"0-9.])|true|false|\"[^\"]*\"(?!:)".r
}
