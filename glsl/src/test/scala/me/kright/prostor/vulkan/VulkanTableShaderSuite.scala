package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.ValueLayout

/** The table as shaders see it. */
class VulkanTableShaderSuite extends VulkanGlslSuite {
  private val numbers = VulkanImageInfo("test/image", VulkanFormat.R32Float, 1, 1, storage = true)
  private val nearest = VulkanSamplerInfo(VulkanFilter.Nearest, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge)

  deviceTest("a storage image is written, then read as a texture through two samplers; an array of textures by its layer") {
    withScope { scope =>
      val size = 8
      val picture = scope(new VulkanImage(numbers.copy(label = "test/picture", width = size, height = size)))
      val layers = scope(new VulkanImage(numbers.copy(label = "test/layers", width = size, height = size, layers = 3)))
      val result = scope(new VulkanBuffer[Int]("test/result", 4))
      val picks = scope(new VulkanBuffer[GpuPick]("test/picks", 1))
      val draw = scope(computeProgram(pushing[StorePush](
        "ivec2 at = ivec2(i % 8, i / 8); imageStore(storages[push.to], at, vec4(at.x + 10 * at.y, 0.0, 0.0, 1.0));")))
      val look = scope(computeProgram(pushing[PicturePush](
        """if (i > 0) return;
          |  vec2 outside = vec2(1.0 + 2.5 / 8.0, 3.5 / 8.0);
          |  push.result.at[0] = int(textureLod(sampler2D(textures[push.picture], samplers[push.near]), outside, 0.0).x);
          |  push.result.at[1] = int(textureLod(sampler2D(textures[push.picture], samplers[push.wrapped]), outside, 0.0).x);
          |  push.result.at[2] = int(textureLod(sampler2DArray(arrays[push.layers], samplers[push.near]), vec3(0.5, 0.5, 2.0), 0.0).x);
          |  push.result.at[3] = textureSize(sampler2DArray(arrays[push.layers], samplers[push.near]), 0).z;""".stripMargin)))
      for (layer <- 0 until 3) fill(layers, layer, 100f + layer)
      device.queue.run("test/look") { list =>
        list.writes(picture.whole).compute("test/draw") { commands =>
          commands.bind(draw)
          commands.push(StorePush(layers.view(layers = 0 to 0).texture, picture.whole.storage))
          commands.dispatch(1, 1, 1)
        }
        list.writes(result).compute("test/look") { commands =>
          commands.bind(look)
          commands.push(PicturePush(picture.whole.texture, layers.whole.textureArray, device.samplers(nearest),
            device.samplers(nearest.copy(wrapU = VulkanWrap.Repeat)), result.output, picks.address))
          commands.dispatch(1, 1, 1)
        }
      }
      assert(read(result.all) == Seq(37, 32, 102, 3))
    }
  }

  deviceTest("each invocation reads a texture of its own, by an index out of a buffer; slots taken while a list is in flight are read by the next") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val count = 200
      val images = Seq.tabulate(count)(i => scope(new VulkanImage(numbers.copy(label = s"test/$i"))))
      val layers = scope(new VulkanImage(numbers.copy(label = "test/layers", layers = 1)))
      val picks = scope(new VulkanBuffer[GpuPick]("test/picks", count))
      val results = Seq.tabulate(2)(i => scope(new VulkanBuffer[Int](s"test/result $i", count / 2)))
      val program = scope(computeProgram(pushing[PicturePush](
        """if (i >= 100) return;
          |  int pick = push.picks.at[i].picture;
          |  push.result.at[i] = int(textureLod(sampler2D(textures[nonuniformEXT(pick)], samplers[push.near]), vec2(0.5), 0.0).x);""".stripMargin)))
      val sampler = device.samplers(nearest)

      gate.holding {
        for ((half, k) <- images.grouped(count / 2).zipWithIndex) {
          device.uploads.write(picks.slice(k * count / 2, count / 2))(i => GpuPick(half(half.size - 1 - i).whole.texture))
          half.zipWithIndex.foreach((image, i) => fill(image, layer = 0, 1000f * k + i))
          device.queue.run(s"test/half $k") { list =>
            list.writes(results(k)).compute("test") { commands =>
              commands.bind(program)
              commands.push(PicturePush(half.head.whole.texture, layers.whole.textureArray, sampler, sampler, results(k).output,
                GpuAddress(picks.address.bits + k * count / 2 * picks.elementBytes)))
              commands.dispatch(2, 1, 1)
            }
          }
        }
      }
      for (k <- 0 until 2) assert(read(results(k).all) == Seq.tabulate(count / 2)(i => 1000 * k + count / 2 - 1 - i))
    }
  }

  deviceTest("a handle pushed after the close of its image, before the slot is free and after it, is refused by its field") {
    withScope { scope =>
      val image = new VulkanImage(numbers)
      val layers = scope(new VulkanImage(numbers.copy(label = "test/layers", layers = 1)))
      val result = scope(new VulkanBuffer[Int]("test/result", 1))
      val picks = scope(new VulkanBuffer[GpuPick]("test/picks", 1))
      val program = scope(computeProgram(pushing[PicturePush]("push.result.at[0] = push.picture;")))
      val sampler = device.samplers(nearest)
      val push = PicturePush(image.whole.texture, layers.whole.textureArray, sampler, sampler, result.output, picks.address)

      def refusalOf(pushed: PicturePush): String = {
        intercept[IllegalStateException](device.queue.run("test/refused") { list =>
          list.writes(result).compute("test") { commands =>
            commands.bind(program)
            commands.push(pushed)
          }
        }).getMessage.nn
      }

      val slot = image.whole.texture.index
      image.close()
      assert(refusalOf(push) == s"test/program: PicturePush.picture is $slot, and in this slot of `textures` is test/image, which is closed")
      device.queue.flush().await()
      assert(refusalOf(push) == s"test/program: PicturePush.picture is $slot, and this slot of `textures` is empty: what was there is closed")
      assert(refusalOf(push.copy(picture = GpuHandle(-1))) == s"test/program: PicturePush.picture is -1, and `textures` has ${device.table.size} slots")
      val texture: GpuTexture = device.table.add(GpuHandleKind.Texture, layers.whole.handle, layers)
      assert(refusalOf(push.copy(picture = texture, wrapped = GpuHandle(200))) ==
        "test/program: PicturePush.wrapped is 200, and this slot of `samplers` is empty: what was there is closed")
    }
  }

  deviceTest("a stale index shows a magenta checker, in an array of textures too, and one of a storage image writes nowhere") {
    withScope { scope =>
      val image = new VulkanImage(numbers.copy(label = "test/closed"))
      val program = scope(computeProgram(pushing[PicturePush](
        """if (i > 63) return;
          |  int stale = push.picks.at[0].picture;
          |  int layered = push.picks.at[1].picture;
          |  ivec3 at = ivec3(i % 8, i / 8, 0);
          |  vec4 seen = texelFetch(sampler2D(textures[stale], samplers[push.near]), at.xy, 0);
          |  vec4 also = texelFetch(sampler2DArray(arrays[layered], samplers[push.near]), at, 0);
          |  imageStore(storages[push.picks.at[2].picture], at.xy, vec4(1.0));
          |  push.result.at[i] = seen == also ? int(packUnorm4x8(seen)) : -1;""".stripMargin)))
      val picks = scope(new VulkanBuffer[GpuPick]("test/picks", 3))
      val result = scope(new VulkanBuffer[Int]("test/result", 64))
      val live = scope(new VulkanImage(numbers.copy(label = "test/live", layers = 1)))
      val stale = Seq(image.whole.texture.index, image.whole.textureArray.index, image.whole.storage.index)
      device.uploads.write(picks.all)(i => GpuPick(GpuHandle(stale(i))))
      image.close()
      device.queue.flush().await()
      assert(device.table.fault(GpuHandleKind.Texture, stale.head) != null && device.lifetimes.live.forall(!_.label.startsWith("table")))

      device.queue.run("test/stale") { list =>
        list.writes(result).compute("read") { compute =>
          compute.bind(program)
          val sampler = device.samplers(nearest)
          compute.push(PicturePush(live.view().texture, live.whole.textureArray, sampler, sampler, result.output, picks.address))
          compute.dispatch(1, 1, 1)
        }
      }
      assert(read(result.all) == Seq.tabulate(64)(i => if ((i + i / 8) % 2 == 0) 0xffff00ff else 0xff000000))
    }
  }

  private def fill(image: VulkanImage, layer: Int, value: Float)(using VulkanDevice): Unit = {
    device.uploads.writeImage(image, layer = layer) { texels =>
      for (i <- 0 until image.info.width * image.info.height) texels.setAtIndex(ValueLayout.JAVA_FLOAT, i, value)
    }
  }
}
