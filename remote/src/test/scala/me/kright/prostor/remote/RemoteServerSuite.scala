package me.kright.prostor.remote

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.model.Placement
import me.kright.prostor.tone.Screen
import me.kright.prostor.scene.SceneView
import me.kright.prostor.view.DisplayArea
import me.kright.prostor.vulkan.*

import java.io.IOException
import java.net.URI
import java.nio.file.Path
import java.util.concurrent.{CompletableFuture, TimeUnit}
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** One outside asks a program, by HTTP and MCP to the end, and finds what was planted. */
class RemoteServerSuite extends RemoteAppTests {
  private def isRed(rgb: (Int, Int, Int)): Boolean = rgb._1 > 60 && rgb._1 > 3 * rgb._2
  private def isGreen(rgb: (Int, Int, Int)): Boolean = rgb._2 > 60 && rgb._2 > 3 * rgb._1

  /** the greatest difference of a byte, and how many pixels differ by more than 2 */
  private def difference(a: McpAnswer, b: McpAnswer): (Int, Int) = {
    val far = for (y <- 0 until a.picture.getHeight; x <- 0 until a.picture.getWidth) yield {
      val (one, two) = (a.rgb(x, y), b.rgb(x, y))
      Math.max(Math.abs(one._1 - two._1), Math.max(Math.abs(one._2 - two._2), Math.abs(one._3 - two._3)))
    }
    (far.max, far.count(_ > 2))
  }

  for (version <- McpProtocol.modern ++ McpProtocol.legacy) cardTest(s"a client of $version learns what the program is and gets the picture that `savePng` writes") { card =>
    withYard(card, version) { yard =>
      val file = Path.of("target", s"remote-$version.png")
      yard.turn()
      yard.app.savePng(file)
      val saved = ImageIO.read(file.toFile).nn
      yard.meanwhile { client =>
        assert(client.instructions.startsWith("The running program \"yard\": a yard with boxes.\n") && client.instructions.length < 4096)
        assert(client.tools.toSet == Set("picture", "pixel", "pick", "nodes", "explain", "counts", "frame", "image", "settings"))
        val seen = client.call("picture")
        assert(seen.text.startsWith("The window, 320 x 180 pixels. For `pixel` and `pick`: x = 0 + 1 · x here, y = 0 + 1 · y here."), seen.text)
        assert((seen.picture.getWidth, seen.picture.getHeight) == (320, 180))
        for (y <- 0 until 180; x <- 0 until 320) assert((seen.picture.getRGB(x, y) & 0xffffff) == (saved.getRGB(x, y) & 0xffffff))
      }
    }
  }

  cardTest("a window of HDR gives the picture that `savePng` writes too, for a display of sRGB") { card =>
    withYard(card) { yard =>
      setScreen(yard.app, Screen(VulkanSignal.Hdr10, peak = 1000))
      yard.turn()
      val file = Path.of("target", "remote-hdr.png")
      yard.app.savePng(file)
      val saved = ImageIO.read(file.toFile).nn
      val seen = yard.ask("picture").picture
      for (y <- 0 until 180; x <- 0 until 320) assert((seen.getRGB(x, y) & 0xffffff) == (saved.getRGB(x, y) & 0xffffff))
      assert(yard.app.canvas.shown(0).info.format != VulkanFormat.Rgba8)
    }
  }

  cardTest("while nothing is drawn yet for another size of the window, a picture and a part of it are of the last one") { card =>
    withYard(card) { yard =>
      yard.turn()
      yard.app.canvas.resize(200, 400)
      new WindowPicture(yard.app, window = 0, Some(DisplayArea(300, 160, 20, 20))).close()
      assert(intercept[IllegalArgumentException](new WindowPicture(yard.app, window = 0, Some(DisplayArea(0, 200, 20, 20)))).getMessage.nn.contains("beyond the window of 320 x 180"))
    }
  }

  cardTest("a part of the window; a pixel of it and the thing there, by the same x and y") { card =>
    withYard(card) { yard =>
      val part = yard.ask("picture", """{"part":[150,80,20,30]}""")
      assert((part.picture.getWidth, part.picture.getHeight) == (20, 30) && part.text.contains("x = 150 + 1 · x here, y = 80 + 1 · y here"))
      assert(isRed(part.rgb(10, 10)))
      val pixel = yard.ask("pixel", """{"x":160,"y":90}""").text
      assert(pixel.contains(" cd/m2, 5.") && pixel.contains("`pick` tells"), pixel)
      assert(yard.ask("pick", """{"x":160,"y":90}""").text.startsWith("red/red: mesh red, material red, at "))
      assert(yard.ask("pixel", """{"x":3,"y":3}""").text.contains("the background"))
      assert(yard.ask("pick", """{"x":3,"y":3}""").text.startsWith("No thing of the scene"))
      assert(yard.refusal("pixel", """{"x":320,"y":0}""").contains("the windows show 320 x 180 pixels"))
      assert(yard.refusal("picture", """{"part":[300,0,100,10]}""").contains("beyond the window of 320 x 180"))
      assert(yard.refusal("picture", """{"window":1}""").contains("there are 1"))
      assert(yard.refusal("picture", """{"window":0,"stops":1}""").contains("`fov` makes that one nearer"))
    }
  }

  cardTest("the scene from the place of the window, with shadows of its own, is what the window shows") { card =>
    withYard(card) { yard =>
      for (_ <- 0 until 3) yard.turn()
      val window = yard.ask("picture")
      val scene = yard.ask("picture", """{"stops":0}""")
      val (greatest, count) = difference(window, scene)
      info(s"$count pixels differ, by $greatest at most")
      assert(count < 30, greatest)
      val brighter = yard.ask("picture", """{"stops":1}""")
      assert(brighter.rgb(20, 170)._1 > window.rgb(20, 170)._1 + 20, "the floor")
    }
  }

  cardTest("a thing behind the eye is looked at by its path, and the windows show nothing of it: the frames are those of a run that nobody asks") { card =>
    var alone = Array.empty[Byte]
    withYard(card) { yard =>
      for (_ <- 0 until 12) yard.turn()
      alone = shownBy(yard.app).bytes
    }
    withYard(card) { yard =>
      val green = yard.ask("picture", """{"node":"green","width":200,"height":200,"stops":2}""")
      assert((green.picture.getWidth, green.picture.getHeight) == (200, 200) && isGreen(green.rgb(100, 100)) && !isGreen(green.rgb(3, 3)))
      val wide = yard.ask("picture", """{"from":[0,3,0],"to":[0,0,-6],"fov":0.3,"stops":2}""")
      assert(isGreen(wide.rgb(640, 330)) && wide.text.contains("1280 x 720 pixels from 0 3 0 towards 0 0 -6, 0.3 radians high"), wide.text)
      val top = yard.ask("picture", """{"node":"green","view":"Normals","from":[0,8,-6.001]}""").rgb(640, 360)
      assert(top._2 > 240 && top._1 < 200 && top._3 < 200, "it looks up")
      assert(yard.refusal("picture", """{"node":"gren"}""").startsWith("no node is called 'gren', there are floor, floor/floor, red, red/red, green"))
      assert(yard.refusal("picture", """{"from":[1,1,1],"to":[1,1,1]}""").contains("the very place"))
      yard.turn()
      assert(shownBy(yard.app).bytes.sameElements(alone))
    }
  }

  cardTest("numbers in place of light: the first view is made beside the frames, and the window goes on in light") { card =>
    withYard(card, atOnce = false) { yard =>
      for (_ <- 0 until 100 if !yard.app.isWorldReady || yard.app.loading.isGoingOn) {
        yard.turn()
        Thread.sleep(50)
      }
      val before = yard.turns
      val layers = yard.ask("picture", """{"view":"Layers"}""")
      info(s"${yard.turns - before} turns, the longest answer ${Math.round(yard.longest * 1000)} ms")
      assert(layers.text.contains("Layers: surfaces one behind another: 0 is #000000, 1 is #2659ff, 2 is #26cc33"), layers.text)
      assert(isGreen(layers.rgb(160, 90)) || layers.rgb(160, 90)._1 > 100, "a box over the floor")
      assert(layers.rgb(20, 170)._3 > 200, "the floor alone")
      assert(yard.app.view == null && isRed(yard.ask("picture").rgb(160, 90)))
      yard.app.view = SceneView.Overdraw
      yard.turn()
      val switched = yard.ask("picture").text
      assert(switched.contains("It shows the view Overdraw in place of light"), switched)
      if (yard.app.scene.views.refusal(SceneView.Rays) != null) assert(yard.refusal("picture", """{"view":"Rays"}""").contains("hasRays = true"))
      assert(yard.refusal("picture", """{"view":"Depth"}""").contains("one of Overdraw, Layers"))
    }
  }

  cardTest("a hidden thing is found: `nodes` marks it, `explain` says by whose word") { card =>
    withYard(card) { yard =>
      val nodes = yard.ask("nodes").text
      assert(nodes.startsWith("4 roots with 8 nodes in all\n") && nodes.contains("\nblue at 2 0 6, 1 node below, HIDDEN\nblue/blue at 2 0 6, 1 part, HIDDEN") && nodes.contains("\nred/red at 0 0 6, 1 part\n"), nodes)
      assert(yard.ask("explain", """{"node":"blue"}""").text.contains("is hidden by `show` of blue"))
      assert(yard.ask("explain", """{"node":"red"}""").text.contains("display 1"))
      assert(yard.ask("nodes", """{"containing":"RE"}""").text.linesIterator.length == 5, "red and green")
      assert(yard.ask("nodes", """{"containing":"car"}""").text.endsWith("None has these letters"))
      assert(yard.refusal("explain", """{"node":"car"}""").contains("there are floor, floor/floor, red"))
      assert(yard.refusal("explain", """{"node":"red","stand":1}""").contains("stands at 1 places"))
      assert(yard.ask("counts").text.startsWith("4 objects in the scene, 1 hidden\ndisplay 1: "))
    }
  }

  cardTest("a deep tree is shown by steps, and a forest by its first place") { card =>
    withYard(card) { yard =>
      val scene = yard.app.scene
      val house = scene.add(Placement.at(5, 0, 0))
      var last = house
      for (i <- 0 until 5) last = scene.add(Placement.at(0, 1, 0), under = last)
      for (i <- 0 until 400) scene.add(Placement.at(i, 0, 0), under = last)
      val all = yard.ask("nodes").text
      assert(all.startsWith("5 roots with 414 nodes in all") && all.endsWith("deeper ones are not listed: `depth`, `under` or `containing`"), all)
      assert(yard.ask("nodes", s"""{"under":"$last"}""").text.endsWith("101 more: ask with `under` or `containing`"))
    }
  }

  cardTest("a pass of the program that writes no number is found: `image` tells where, `frame` which pass it is") { card =>
    withYard(card) { yard =>
      import yard.app.given
      val spoilt = yard.app.scope(new VulkanImage(VulkanImageInfo("game/fog", VulkanFormat.Rgba16Float, 64, 32, target = true)))
      val good = new VulkanRenderPass("game/fog", ArraySeq(VulkanAttachment(spoilt.whole, VulkanLoad.Clear(3f, 1f, 0f, 1f))))
      val bad = new VulkanRenderPass("game/fog corner", ArraySeq(VulkanAttachment(spoilt.whole, VulkanLoad.Clear(Float.NaN, 1f, 0f, 1f))))
      yard.passes = { list =>
        list.render(good)(_ => ())
        list.render(bad, 40, 20, 4, 4)(_ => ())
      }
      assert(yard.ask("image").text.contains("game/fog: 64x32 Rgba16Float"))
      val fog = yard.ask("image", """{"image":"fog"}""")
      assert(fog.text.contains("r: from 3 to 3, the mean 3") && fog.text.contains("**16 texels with an infinity or nan**, the first at 40, 20"), fog.text)
      assert(fog.rgb(41, 21) == (255, 0, 255) && fog.rgb(0, 0)._1 > 200)
      val part = yard.ask("image", """{"image":"fog","part":[0,0,8,4],"white":6}""")
      assert(part.text.contains("no infinity and no nan\nblack is 0 and white 6") && part.picture.getWidth == 8 && Math.abs(part.rgb(0, 0)._1 - 188) <= 1, part.text)
      val frame = yard.ask("frame").text
      assert(frame.contains("game/fog corner: ") && frame.contains("-> game/fog") && frame.contains("main/color_over_depth") && !frame.contains("nobody has observed"), frame)
      assert(yard.app.device.queue.observer == null)
      assert(yard.refusal("image", """{"image":"fgo"}""").startsWith("No image has \"fgo\" in its name. There are\n"))
      assert(yard.refusal("image", """{"image":"main/"}""").contains("is in the names of "))
      assert(yard.refusal("image", """{"image":"fog","mip":3}""").contains("has 1 mip and 1 layer"))
    }
  }

  cardTest("the picture before the tone is told in cd/m2 and its depth in metres, as `pixel` tells them") { card =>
    withYard(card) { yard =>
      yard.turn()
      val floor = yard.app.pixel(20, 170)
      val light = yard.ask("image", """{"image":"main/resolved","part":[20,170,1,1]}""").text
      val told = """g: from ([\d.]+) to""".r.findFirstMatchIn(light).get.group(1).nn.toDouble
      assert(light.contains("cd/m2") && Math.abs(told / floor.radiance.g - 1) < 0.02, s"$light, $floor")
      val depth = yard.ask("image", """{"image":"main/depth","part":[20,170,1,1]}""").text
      val metres = """from ([\d.]+) m to""".r.findFirstMatchIn(depth).get.group(1).nn.toDouble
      assert(metres <= floor.distance && metres > 0.7 * floor.distance, s"$depth, $floor")
    }
  }

  cardTest("without perspective the depth is in metres from the eye too") { card =>
    withYard(card) { yard =>
      val camera = new OrbitCamera(OrbitView.looking(from = Pga3dPoint(0, 2, 0), to = Pga3dPoint(0, 0, 6)))
      camera.isOrthographic = true
      yard.look = () => yard.app.look(camera)
      yard.turn()
      val floor = yard.app.pixel(20, 90)
      val depth = yard.ask("image", """{"image":"main/depth","part":[20,90,1,1]}""").text
      val metres = """from ([\d.]+) m to""".r.findFirstMatchIn(depth).get.group(1).nn.toDouble
      assert(Math.abs(metres / floor.distance - 1) < 0.01 && metres > 5 && metres < 8, s"$depth, $floor")
      assert(yard.ask("image", """{"image":"main/depth"}""").rgb(20, 90)._1 > 20)
    }
  }

  cardTest("settings are read as lines, changed by a line and put back by what is answered; an unknown name and a value that cannot be are refused") { card =>
    withYard(card) { yard =>
      val before = yard.app.settings
      assert(yard.ask("settings").text == before.text)
      val changed = yard.ask("settings", """{"change":"samples = 1\nlight.sun = none"}""").text
      assert(yard.app.drawnSettings == before.copy(samples = 1, light = before.light.copy(sun = null)))
      assert(changed.contains("Now:\nlight.sun = none\nsamples = 1\n") && changed.contains("light.sun.side = 2048"), changed)
      val back = changed.substring(changed.indexOf("before, to put back:\n") + 21).nn
      yard.ask("settings", Json.of("change" -> Json.Text(back)).toString)
      assert(yard.app.drawnSettings == before)
      assert(yard.ask("settings", """{"change":"samples = 4"}""").text == "Nothing is another than before.")
      assert(yard.refusal("settings", """{"change":"sample = 1"}""").contains("there is no `sample`; there are border, color, cullsMeshlets, eye.age"))
      assert(yard.refusal("settings", """{"change":"samples = 3"}""").contains("3 samples"))
      assert(yard.refusal("settings", """{"change":"scale = big"}""").contains("scale = big"))
      assert(yard.refusal("settings", """{"change":"no shadows"}""").contains("no line `name = value`"))
      assert(yard.app.settings == before)
    }
  }

  cardTest("a tool of the program is asked as those of the engine; a picture after a change shows it") { card =>
    withYard(card) { yard =>
      val x = RemoteParameter.number("x", "metres to the left", -10, 10, isRequired = true)
      yard.remote.add(RemoteTool("move_red", "puts the red box aside", ArraySeq(x), changes = true) { asked =>
        yard.app.scene.move(yard.app.scene.node("red"), Placement.at(asked(x), 0, 6))
        RemoteAnswer("moved")
      })
      assertThrows[IllegalArgumentException](yard.remote.add(RemoteTool("pixel", "")(_ => RemoteAnswer(""))))
      yard.meanwhile { client =>
        assert(client.tools.contains("move_red") && isRed(client.call("picture").rgb(160, 90)))
        assert(client.call("move_red", """{"x":4}""").text == "moved")
        assert(!isRed(client.call("picture").rgb(160, 90)))
      }
    }
  }

  cardTest("before there is a scene in the picture it is said why") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue)) { app =>
      val yard = new Yard(app, "2025-06-18")
      assert(yard.refusal("nodes").contains("The program has drawn no scene"))
      assert(yard.refusal("picture", """{"stops":1}""").contains("`frame` and `image`"))
      assert(yard.ask("picture").picture.getWidth == 160)
    }
  }

  cardTest("a second program with the port of the first says so and goes on without a door, the first is asked as before") { card =>
    val told = ArrayBuffer[String]()
    withYard(card) { first =>
      val address = first.remote.address.nn
      withYard(card, port = URI.create(address).getPort, tell = told += _) { second =>
        assert(second.remote.address == null)
        assert(told.count(line => line.contains("the port") && line.contains("is taken") && line.contains("port = …")) == 1 && !told.exists(_.contains("claude mcp add")), told)
        second.remote.add(RemoteTool("nothing", "")(_ => RemoteAnswer("")))
        val began = System.nanoTime()
        second.turn()
        second.remote.answer(waitS = 60)
        assert(System.nanoTime() - began < 30e9, "it waits for nobody")
      }
      assert(first.ask("nodes").text.contains("red"))
    }
  }

  cardTest("a door is shut while the program goes on, and who waits is told so; the port is free at once for another, time after time") { card =>
    withYard(card) { yard =>
      val port = URI.create(yard.remote.address).getPort
      yard.remote.close()
      for (_ <- 0 until 3) {
        val remote = new RemoteServer(yard.app, port, beginS = 30)
        assert(remote.address.nn.contains(s":$port/"))
        val client = new McpClient(remote.address.nn, McpProtocol.modern.head)
        val answer = CompletableFuture.supplyAsync(() => client.call("counts"), task => { val _ = Thread.ofVirtual().start(task) })
        Thread.sleep(200)
        val began = System.nanoTime()
        remote.close()
        assert(System.nanoTime() - began < 1.5e9)
        val told = answer.get(5, TimeUnit.SECONDS)
        assert(told.isError && told.text.startsWith("The door is shut"), told.text)
        assertThrows[IOException](client.call("counts"))
      }
    }
  }

  cardTest("a client is told the address once, and it is good for the next start") { card =>
    val told = ArrayBuffer[String]()
    var port = 0
    for (_ <- 0 until 2) withYard(card, port = port, tell = told += _) { yard =>
      yard.ask("counts")
      port = URI.create(yard.remote.address).getPort
    }
    val commands = told.filter(_.endsWith(s"claude mcp add --scope user --transport http prostor http://127.0.0.1:$port/mcp"))
    assert(commands.length == 2 && commands(0) == commands(1), told)
  }
}
