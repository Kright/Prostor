ThisBuild / organization := "me.kright"
ThisBuild / version := "0.1.0-SNAPSHOT"
// the long-term line: a program on any Scala from 3.9 can read the library
ThisBuild / scalaVersion := "3.9.0"
ThisBuild / homepage := Some(url("https://kright.me/en/prostor"))
ThisBuild / organizationName := "Igor Slobodskov"
ThisBuild / developers := List(Developer(id = "Kright", name = "Igor Slobodskov", email = "simplicivy@gmail.com", url = url("https://kright.me/about")))
ThisBuild / scmInfo := Some(ScmInfo(url("https://github.com/Kright/Prostor"), "scm:git:https://github.com/Kright/Prostor.git", "scm:git:git@github.com:Kright/Prostor.git"))
ThisBuild / licenses := List("MIT" -> url("https://opensource.org/licenses/MIT"))
ThisBuild / startYear := Some(2026)
// 0.1.1 may stand in for 0.1.0, 0.2.0 may not: sbt stops a program that gets both, where it would have taken the newer in silence
ThisBuild / versionScheme := Some("early-semver")
ThisBuild / publishMavenStyle := true
ThisBuild / pomIncludeRepository := { _ => false }
// `publishSigned` lays a release into target/sona-staging, where tools/check-release looks at it, and `sonaUpload` sends it; a snapshot goes out at once
ThisBuild / publishTo := (if (isSnapshot.value) Some("central-snapshots" at "https://central.sonatype.com/repository/maven-snapshots/") else localStaging.value)

val lwjglVersion = "3.4.3"
val gametoolsVersion = "0.13.2"
val jsoniterVersion = "2.45.0"
val jtsVersion = "1.20.0"
val imguiJavaVersion = "1.92.7.1"

// A module brings the natives that it calls, for both systems, so a program names none: natives/README.md. They are of Compile, though they hold no classes, and modules
// stand on each other by `compile`, not by `compile->compile`: with either of the two otherwise some natives are lost on the way to a program.
def lwjgl(library: String): Seq[ModuleID] = ("org.lwjgl" % library % lwjglVersion) +: lwjglNatives(library, "compile")

// for `src/testkit`, and so for the suites; without the word `test` the pom gives such a library to every program
val forTests = "testkit;test"

def lwjglForTests(library: String): Seq[ModuleID] = ("org.lwjgl" % library % lwjglVersion % forTests) +: lwjglNatives(library, forTests)

def lwjglNatives(library: String, use: String): Seq[ModuleID] =
  Seq("natives-linux", "natives-windows").map("org.lwjgl" % library % lwjglVersion % use classifier _)

// What tests need is nobody else's business. Not by `makePomConfiguration`: a library that is of both, `lwjgl-spvc`, keeps its lines of tests then
val withoutTests: scala.xml.Node => scala.xml.Node = {
  import scala.xml.{Node, NodeSeq}
  import scala.xml.transform.{RewriteRule, RuleTransformer}
  new RuleTransformer(new RewriteRule {
    override def transform(node: Node): Seq[Node] = if (node.label == "dependency" && (node \ "scope").text == "test") NodeSeq.Empty else node
  })
}

def licenceIn(jar: TaskKey[File]): Setting[?] = Compile / jar / mappings += file("LICENSE") -> s"META-INF/licenses/${moduleName.value}/LICENSE"

// sbt runs the forked tests of one module at a time by default
Global / concurrentRestrictions := Seq(Tags.limit(Tags.CPU, 8), Tags.limit(Tags.ForkedTestGroup, 4))

// the cards that suites have seen since the build was loaded: one that is lost after that fails its tests, whatever JVM they are in
val seenCards = settingKey[File]("written and read by VulkanSeenCards of the tests")
ThisBuild / seenCards := {
  val file = java.io.File.createTempFile("prostor-seen-cards", ".txt")
  file.deleteOnExit()
  file
}

// a validation layer newer than the system's, if it was put there; the loader prefers it
val validationLayers = file(".tools/vulkan-layers/share/vulkan/explicit_layer.d").getAbsoluteFile

lazy val commonSettings = Seq(
  scalacOptions ++= Seq(
    "-Yexplicit-nulls",
    "-Werror",
    "-language:strictEquality",
    "-java-output-version:25",
    // without it scalac 3.9.0 crashes on a missing given with LWJGL on the class path instead of reporting it
    "-Ximport-suggestion-timeout:0",
  ),
  libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.20" % forTests,
  licenceIn(packageBin),
  licenceIn(packageSrc),
  licenceIn(packageDoc),
  pomPostProcess := withoutTests,
  // not in TestKitPlugin: the plugin of IntelliJ sets it as well, and which of two plugins has the last word is not known
  intellijTestConfigurations := ivyConfigurations.value.filter(use => use.name == Test.name || use == TestKit),
  Test / testOptions += Tests.Argument(TestFrameworks.ScalaTest, "-S", "42"),
  Test / fork := true,
  Test / javaOptions += "--enable-native-access=ALL-UNNAMED",
  // windows of tests take the focus from whoever types at this desktop: they open where PROSTOR_TEST_DISPLAY says, `:0` for one, else nowhere
  Test / envVars ++= Map("DISPLAY" -> sys.env.getOrElse("PROSTOR_TEST_DISPLAY", ""), "WAYLAND_DISPLAY" -> ""),
  // llvmpipe draws on all cores otherwise, and the machine may be shared
  Test / envVars += "LP_NUM_THREADS" -> "4",
  Test / envVars += "PROSTOR_SEEN_CARDS" -> seenCards.value.getPath,
  Test / envVars ++= (if (validationLayers.isDirectory) Map("VK_ADD_LAYER_PATH" -> validationLayers.getPath) else Map.empty[String, String]),
  // here, so that no module counts allocations in an ordinary JVM
  suitesIn(jvms = 1),
)

// of `run`; `tools/deck` and `tools/bench` read the options of Java too
lazy val programSettings = Seq(
  run / fork := true,
  run / baseDirectory := (ThisBuild / baseDirectory).value,
  run / javaOptions ++= IO.readLines(file("tools/program.jvm")),
)

// of a program in `examples`: read, run and copied, not published
lazy val exampleSettings = commonSettings ++ programSettings ++ Seq(
  publish / skip := true,
  // nobody's loudspeakers belong to a suite
  Test / envVars += "SDL_AUDIO_DRIVER" -> "dummy",
)

// A jar with a library of others that we build, no code. Its licences are those of what is inside, by the page `licences`.
//
// @param artifact without its `-linux` or `-windows`
// @param readme   says that it is no release of its authors, and where the source is
def ownNatives(system: String, artifact: String, readme: File, licences: File): Seq[Setting[?]] = {
  val licencesInJar = licences -> s"META-INF/licenses/$artifact-$system/LICENCES.md"
  // Central asks for a jar of sources and one of documentation; there is nothing for them here but a word on where the source is
  val words = Seq(readme -> "README.md", licencesInJar)
  Seq(
    moduleName := s"$artifact-$system",
    crossPaths := false,
    autoScalaLibrary := false,
    // suites get the very jar that is published
    exportJars := true,
    Compile / packageBin / mappings += licencesInJar,
    Compile / packageSrc / mappings := words,
    Compile / packageDoc / mappings := words,
  )
}

val ofGcc = List("GPL-3.0-or-later WITH GCC-exception-3.1" -> url("https://www.gnu.org/licenses/gcc-exception-3.1.html"))
val ofMinGW = List("ZPL-2.1" -> url("https://opensource.org/license/zpl-2-1"))

// ktx/README.md, natives/DESIGN.md
def ktxNatives(system: String, licencesOfSystem: List[(String, URL)] = Nil): Seq[Setting[?]] = ownNatives(system, "prostor-ktx-natives", file("ktx/README.md"), file("ktx/LICENCES.md")) ++ Seq(
  name := s"Unofficial build of KTX-Software for Prostor, ${system.capitalize}",
  description := s"libktx for ${system.capitalize} x86-64, an unofficial build of KTX-Software by Khronos, made for the graphics engine Prostor and not by Khronos: " +
    "without the ETC decoder of Ericsson, of the tag v5.0.0-rc2, commit 16059fa93d834242a0aaed9bb54952d76b143fac. Its version is that of Prostor.",
  licenses := List(
    "Apache-2.0" -> url("https://www.apache.org/licenses/LICENSE-2.0"),
    "MIT" -> url("https://opensource.org/license/mit"),
    "BSD-3-Clause" -> url("https://opensource.org/license/bsd-3-clause"),
    "BSD-1-Clause" -> url("https://opensource.org/license/bsd-1-clause"),
    "Unlicense" -> url("https://unlicense.org"),
  ) ++ ofGcc ++ licencesOfSystem,
)

// acoustics/NATIVES.md, acoustics/DESIGN.md
def acousticsNatives(system: String, licencesOfSystem: List[(String, URL)] = Nil): Seq[Setting[?]] =
  ownNatives(system, "prostor-acoustics-natives", file("acoustics/NATIVES.md"), file("acoustics/LICENCES.md")) ++ Seq(
    name := s"Unofficial build of Steam Audio for Prostor, ${system.capitalize}",
    description := s"phonon for ${system.capitalize} x86-64, an unofficial and changed build of Steam Audio by Valve, made for the graphics engine Prostor and not by Valve: " +
      "without parts of Intel and MySOFA, of the tag v4.8.1, commit 0da18255cca520771f363ee01f100572b39a308e. Its version is that of Prostor.",
    licenses := List(
      "Apache-2.0" -> url("https://www.apache.org/licenses/LICENSE-2.0"),
      "BSD-3-Clause" -> url("https://opensource.org/license/bsd-3-clause"),
      "LicenseRef-CIPIC" -> url("https://github.com/ValveSoftware/steam-audio/blob/v4.8.1/core/THIRDPARTY.md#cipic-hrtf-database"),
    ) ++ ofGcc ++ licencesOfSystem,
  )

// The suites of a module, in turn in each of `jvms` that run side by side, one if it says nothing; how many run at once in all modules together is limited above.
// More groups than run at once, so that a JVM with two long suites is not waited for; 12 for `engine` are no faster than 5. Suites of windows that are seen
// stay in one JVM, for two would fight for the focus: `glfw` has several, `engine` one.
//
// Where allocations are counted LWJGL calls through JNI, for through FFM a call may make 40 bytes for ever, and HotSpot compiles at once:
// beside a busy machine it inlines otherwise from run to run. See vulkan/DESIGN.md. The options are in a file, for `tools/deck` gives them too.
// How much HotSpot spares hangs on what has run before as well: a suite that compares two numbers wants a JVM of its own, `ofAllocations`.
def suitesIn(jvms: Int, ofAllocations: Int = 1): Setting[?] = Test / testGrouping := {
  val options = (Test / forkOptions).value
  val (counting, others) = (Test / definedTests).value.sortBy(_.name).partition(_.name.endsWith("AllocationSuite"))
  val throughJni = options.withRunJVMOptions(options.runJVMOptions ++ IO.readLines(file("tools/allocation-suites.jvm")))
  def groups(name: String, tests: Seq[TestDefinition], count: Int, how: ForkOptions) = for (i <- 0 until count) yield {
    val suites = for ((suite, number) <- tests.zipWithIndex if number % count == i) yield suite
    Tests.Group(s"$name $i", suites, Tests.SubProcess(how))
  }
  groups("suites", others, jvms, options) ++ groups("allocations", counting, ofAllocations, throughJni)
}

lazy val root = (project in file("."))
  .settings(commonSettings)
  .settings(
    name := "prostor",
    publish / skip := true,
    // read by ThirdPartySuite. `bench` stands on helpers of tests, and so its program has scalatest
    Test / resourceGenerators += Def.task {
      val ofPrograms = (Runtime / externalDependencyClasspath).all(ScopeFilter(inAnyProject -- inProjects(bench))).value.flatten
      val ofTests = (Test / externalDependencyClasspath).all(ScopeFilter(inAnyProject)).value.flatten
      val lines = for ((use, jars) <- Seq("program" -> ofPrograms, "test" -> ofTests); library <- jars.flatMap(_.get(moduleID.key)))
        yield s"$use ${library.name.stripSuffix("_3")} ${library.revision}"
      val file = (Test / resourceManaged).value / "me/kright/prostor/libraries.txt"
      IO.writeLines(file, lines.distinct.sorted)
      Seq(file)
    }.taskValue,
  )
  .aggregate(natives, ktxLinux, ktxWindows, vulkan, glfw, glsl, imgui, inspector, model, gltf, scenefile, importer, view, tone, text, sky, stars, sound, voices, acousticsLinux, acousticsWindows, acoustics, smoke, scene, light, raytracing, tracks, loading, engine, monitors, remote, nature, region, osm, scenery, sounds, islands, landscape, street, town, drift, viewer, yard, city, small, editor, bench)

lazy val natives = project
  .settings(commonSettings)
  .settings(
    name := "prostor-natives",
    description := "The native libraries of LWJGL for Prostor, for Linux and Windows: where they are unpacked, and what is said when one is missing.",
    // here, for all that draws stands on it
    Compile / packageBin / mappings += file("NOTICES.txt") -> "META-INF/licenses/prostor-natives/NOTICES.txt",
    libraryDependencies ++= lwjgl("lwjgl") ++ lwjglForTests("lwjgl-stb"),
  )

lazy val ktxLinux = (project in file("ktx/linux"))
  .settings(ktxNatives("linux"))

lazy val ktxWindows = (project in file("ktx/windows"))
  .settings(ktxNatives("windows", licencesOfSystem = ofMinGW))

lazy val vulkan = project
  .settings(commonSettings)
  .settings(
    name := "prostor-vulkan",
    description := "A thin wrapper over Vulkan 1.3: device, memory, command lists, a bindless table, frames, with every handle public.",
    // of lwjgl-spvc only the numbers of SPIR-V are used outside the tests, no natives
    libraryDependencies ++= lwjgl("lwjgl-vma") ++ lwjglForTests("lwjgl-spvc"),
    libraryDependencies += "org.lwjgl" % "lwjgl-spvc" % lwjglVersion,
    libraryDependencies += "org.lwjgl" % "lwjgl-vulkan" % lwjglVersion,
    libraryDependencies += "me.kright" %% "gametools-util" % gametoolsVersion,
    libraryDependencies += "me.kright" %% "gametools-matrix" % gametoolsVersion,
    libraryDependencies += "me.kright" %% "gametools-pga3d" % gametoolsVersion % forTests,
    libraryDependencies ++= lwjglForTests("lwjgl-shaderc"),
    suitesIn(jvms = 4),
  )
  .dependsOn(natives)

lazy val glfw = project
  .settings(commonSettings)
  .settings(
    name := "prostor-glfw",
    description := "Windows, their monitors and the input of the user by GLFW, for Prostor.",
    libraryDependencies ++= lwjgl("lwjgl-glfw"),
  )
  .dependsOn(vulkan % "compile;testkit->testkit")

lazy val glsl = project
  .settings(commonSettings)
  .settings(
    name := "prostor-glsl",
    description := "Texts of GLSL that are put together, replaced and compiled into SPIR-V by shaderc.",
    libraryDependencies ++= lwjgl("lwjgl-shaderc"),
  )
  // the suites of the wrapper that need GLSL are here
  .dependsOn(vulkan % "compile;testkit->testkit")

lazy val imgui = project
  .settings(commonSettings)
  .settings(
    name := "prostor-imgui",
    description := "Panels of Dear ImGui over a finished picture of Prostor.",
    libraryDependencies += "io.github.spair" % "imgui-java-binding" % imguiJavaVersion,
    libraryDependencies ++= Seq("linux", "windows").map(system => "io.github.spair" % s"imgui-java-natives-$system" % imguiJavaVersion),
  )
  .dependsOn(vulkan % "compile;testkit->testkit", glfw % "compile;test->testkit", glsl % "testkit->testkit")

lazy val inspector = project
  .settings(commonSettings)
  .settings(
    name := "prostor-inspector",
    description := "Panels with the times of a frame, the memory by its owners, any image of the frame and the graph of its passes.",
  )
  .dependsOn(vulkan, imgui % "compile;test->testkit")

lazy val model = project
  .settings(commonSettings)
  .settings(
    name := "prostor-model",
    description := "Models as plain data: meshes, materials, images, trees of nodes, and shapes and grounds made in code.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "matrix", "flatarray")
      .map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
  )

lazy val gltf = project
  .settings(commonSettings)
  .settings(
    name := "prostor-gltf",
    description := "Reads glTF 2.0, .glb and .gltf, into models of Prostor.",
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-core" % jsoniterVersion,
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-macros" % jsoniterVersion % Provided,
  )
  .dependsOn(model)

lazy val scenefile = project
  .settings(commonSettings)
  .settings(
    name := "prostor-scenefile",
    description := "What stands where in a world: an immutable value with undo, and its file, a line of JSON a thing.",
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-core" % jsoniterVersion,
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-macros" % jsoniterVersion % Provided,
  )
  .dependsOn(model)

// `import` is a word of Scala, so the project and the package are `importer`
lazy val importer = (project in file("import"))
  .settings(commonSettings)
  .settings(
    name := "prostor-import",
    description := "Prepares models for drawing: coarser versions, tangents, mips, compressed images, and a cache of them on the disk.",
    libraryDependencies ++= Seq("lwjgl-meshoptimizer", "lwjgl-stb").flatMap(lwjgl),
    // Java alone: the libktx of LWJGL holds a decoder whose licence is not open, natives/DESIGN.md
    libraryDependencies += "org.lwjgl" % "lwjgl-ktx" % lwjglVersion,
    libraryDependencies += "me.kright" %% "gametools-util" % gametoolsVersion,
    // no suite here measures time, and what one allocates is counted for its thread alone
    Test / testForkedParallel := true,
  )
  .dependsOn(natives, ktxLinux, ktxWindows, model, gltf % Test)

lazy val view = project
  .settings(commonSettings)
  .settings(
    name := "prostor-view",
    description := "What the parts of Prostor that draw agree on: cameras, displays, units of light, the HDR picture, the environment, shared GLSL.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "matrix", "flatarray").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
  )
  .dependsOn(glsl % "compile;testkit->testkit", model % Test)

lazy val tone = project
  .settings(commonSettings)
  .settings(
    name := "prostor-tone",
    description := "From an HDR picture in cd/m² to what a screen shows, as an eye sees it: adaptation, glare, night, HDR screens.",
    suitesIn(jvms = 2),
  )
  .dependsOn(view % "compile;test->testkit")

lazy val text = project
  .settings(commonSettings)
  .settings(
    name := "prostor-text",
    description := "Lines of text over a finished picture of Prostor.",
    libraryDependencies ++= lwjgl("lwjgl-stb"),
  )
  .dependsOn(natives, view % "compile;test->testkit")

lazy val monitors = project
  .settings(commonSettings)
  .settings(
    name := "prostor-monitors",
    description := "Three monitors in a row before a player: which they are, a window over them, and what is seen through each.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    // what draws the panels is the program's: `prostor-imgui` or another
    libraryDependencies += "io.github.spair" % "imgui-java-binding" % imguiJavaVersion,
  )
  .dependsOn(view, glfw % "compile;test->testkit", imgui % "test->testkit")

lazy val sky = project
  .settings(commonSettings)
  .settings(
    name := "prostor-sky",
    description := "The atmosphere, the sun, the moon, the planets, clouds with their shadows and the light of the night, in physical units.",
    libraryDependencies ++= Seq("pga3d", "flatarray", "mathutil").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
  )
  .dependsOn(view % "compile;test->testkit", tone % Test)

lazy val sound = project
  .settings(commonSettings)
  .settings(
    name := "prostor-sound",
    description := "Things that sound at their places: clips, streams, computed voices, buses with effects, Doppler, two speakers, and the sound card by SDL.",
    libraryDependencies ++= Seq("lwjgl-sdl", "lwjgl-stb").flatMap(lwjgl),
    libraryDependencies ++= Seq("pga3d", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    // nobody's loudspeakers belong to a suite; those that open a device name this driver themselves too, for an IDE does not read this
    Test / envVars += "SDL_AUDIO_DRIVER" -> "dummy",
  )
  .dependsOn(natives, vulkan % "test->testkit")

lazy val voices = project
  .settings(commonSettings)
  .settings(
    name := "prostor-voices",
    description := "Engines, tyres, propellers and the wind for the sound of Prostor, computed and not recorded, each by numbers that change while it plays.",
    libraryDependencies ++= Seq("pga3d", "mathutil").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    Test / envVars += "SDL_AUDIO_DRIVER" -> "dummy",
  )
  .dependsOn(sound % "compile;test->testkit", vulkan % "test->testkit")

lazy val acousticsLinux = (project in file("acoustics/linux"))
  .settings(acousticsNatives("linux"))

lazy val acousticsWindows = (project in file("acoustics/windows"))
  .settings(acousticsNatives("windows", licencesOfSystem = ofMinGW))

lazy val acoustics = project
  .settings(commonSettings)
  .settings(
    name := "prostor-acoustics",
    description := "A head for the sound of Prostor, by which ears tell ahead from behind and above from below, and walls that cast shadows and echoes, by Steam Audio.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "flatarray", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    Test / envVars += "SDL_AUDIO_DRIVER" -> "dummy",
  )
  .dependsOn(natives, acousticsLinux, acousticsWindows, model, sound % "compile;test->testkit", vulkan % "test->testkit")

// data alone; its tests hold the tool that makes them anew
lazy val stars = project
  .settings(commonSettings)
  .settings(
    name := "prostor-stars",
    description := "The 9600 stars an eye sees from the Earth and the face of the moon, as plain data for the sky of Prostor.",
  )
  .dependsOn(sky, view % "test->testkit")

lazy val smoke = project
  .settings(commonSettings)
  .settings(
    name := "prostor-smoke",
    description := "Smoke, dust and steam from sources, moved by the air and lit by the sun, the sky and lamps.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "flatarray", "mathutil", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
  )
  .dependsOn(view % "compile;test->testkit")

lazy val scene = project
  .settings(commonSettings)
  .settings(
    name := "prostor-scene",
    description := "A retained scene on the GPU: objects, materials, culling, levels of detail and mirrors.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "flatarray", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 12),
  )
  .dependsOn(view % "compile;testkit->testkit", model, importer % "testkit->testkit", gltf % "testkit->compile", tone % "test->compile")

lazy val light = project
  .settings(commonSettings)
  .settings(
    name := "prostor-light",
    description := "Lamps and the shadows of lamps, the sun and the moon, for a scene of Prostor.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "flatarray", "mathutil", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 4),
  )
  .dependsOn(scene % "compile;testkit->testkit", tone % "test->compile", sky % "test->compile")

lazy val raytracing = project
  .settings(commonSettings)
  .settings(
    name := "prostor-raytracing",
    description := "Mirror-like reflections by ray tracing for a scene of Prostor, on cards that can.",
  )
  .dependsOn(scene % "compile;test->testkit", light % "test->testkit", sky % "test->compile")

lazy val tracks = project
  .settings(commonSettings)
  .settings(
    name := "prostor-tracks",
    description := "Tracks of tyres on the ground of a scene of Prostor.",
    libraryDependencies ++= Seq("pga3d", "mathutil", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
  )
  .dependsOn(scene % "compile;test->testkit")

lazy val loading = project
  .settings(commonSettings)
  .settings(
    name := "prostor-loading",
    description := "Models and worlds larger than the memory that come into a scene beside the loop of a program.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "flatarray", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 2),
  )
  .dependsOn(scene % "compile;testkit->testkit", importer % "compile;test->testkit", gltf % "compile;test->testkit")

lazy val engine = project
  .settings(commonSettings)
  .settings(
    name := "prostor-engine",
    description := "A lightweight graphics engine over Vulkan 1.3 for games and apps with open worlds: window, input, loop, scene, sky, light.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "mathutil").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 6, ofAllocations = 3),
  )
  .dependsOn(loading % "compile;testkit->testkit", view % "compile;testkit->testkit", tone % "compile;test->testkit", scene, light, raytracing, sky, smoke, importer % "compile;test->testkit", scenefile, text, monitors,
    glfw % "compile;testkit->testkit", glsl, imgui, inspector)

lazy val remote = project
  .settings(commonSettings)
  .settings(
    name := "prostor-remote",
    description := "Lets an agent ask a running program of Prostor what it draws and why, by the Model Context Protocol.",
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-core" % jsoniterVersion,
    // what the server tells of itself
    Compile / resourceGenerators += Def.task {
      val file = (Compile / resourceManaged).value / "me/kright/prostor/remote/version.txt"
      IO.write(file, version.value)
      Seq(file)
    }.taskValue,
  )
  .dependsOn(engine % "compile;test->testkit")

lazy val nature = project
  .settings(commonSettings)
  .settings(
    name := "prostor-nature",
    description := "Land by a function of a place, drawn to the horizon by Prostor: hills, islands, kinds of ground, roads, grass, woods, stones, water.",
    libraryDependencies ++= Seq("pga3d", "flatarray", "mathutil", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 3),
  )
  .dependsOn(engine % "compile;test->testkit")

lazy val region = project
  .settings(commonSettings)
  .settings(
    name := "prostor-region",
    description := "A piece of land as plain data in metres: houses, streets, areas, water, the ground under them, cell by cell, with roofs, bridges and road marks that follow from it.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "pga2dgeom", "flatarray", "mathutil").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    libraryDependencies += "org.locationtech.jts" % "jts-core" % jtsVersion,
  )
  .dependsOn(model)

lazy val osm = project
  .settings(commonSettings)
  .settings(
    name := "prostor-osm",
    description := "Real places of OpenStreetMap for prostor-region: fetches a map and heights, reads them, and guesses what a map does not tell.",
    libraryDependencies ++= Seq("pga3d", "flatarray", "mathutil", "util").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    libraryDependencies += "org.locationtech.jts" % "jts-core" % jtsVersion,
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-core" % jsoniterVersion,
    libraryDependencies += "com.github.plokhotnyuk.jsoniter-scala" %% "jsoniter-scala-macros" % jsoniterVersion % Provided,
  )
  .dependsOn(model, region % "compile;test->testkit")

lazy val scenery = project
  .settings(commonSettings)
  .settings(
    name := "prostor-scenery",
    description := "Draws any region of prostor-region with Prostor: ground, streets, houses, trees, traffic, lamps at night, and the land around it to the horizon.",
    libraryDependencies ++= Seq("pga3d", "pga3dgeom", "flatarray", "mathutil").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 3),
  )
  .dependsOn(engine % "compile;test->testkit", nature, region % "compile;testkit->testkit", osm % "test->testkit")

// `sbt islands/run`, `sbt "drift/run 20.5"`: examples/README.md
lazy val islands = (project in file("examples/islands"))
  .settings(exampleSettings)
  .settings(
    // the plane
    libraryDependencies ++= Seq("physics1d", "pga3dphysics").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
    suitesIn(jvms = 2),
  )
  .dependsOn(engine % "compile;test->testkit", nature, stars, sounds, voices)

lazy val landscape = (project in file("examples/landscape"))
  .settings(exampleSettings)
  // its camera by a gamepad
  .dependsOn(engine % "compile;test->testkit", nature, islands)

// no program: what `drift` and `islands` have in common: sound for a player and for the ear, the list of keys
lazy val sounds = (project in file("examples/sounds"))
  .settings(exampleSettings)
  .dependsOn(engine, sound, acoustics, voices)

// no program: a plain street, and in `src/testkit` a car made in code and a street that repeats, which `bench` draws too
lazy val street = (project in file("examples/street"))
  .settings(exampleSettings)
  .dependsOn(light % "compile;test->testkit", loading, raytracing % "testkit", stars, engine % "testkit;test->testkit")

// no program: the old town that `drift` goes through
lazy val town = (project in file("examples/town"))
  .settings(exampleSettings)
  .dependsOn(engine % "compile;test->testkit")

lazy val drift = (project in file("examples/drift"))
  .settings(exampleSettings)
  .dependsOn(town, street % "compile;test->testkit", engine % "compile;test->testkit", tracks, sounds, voices, sound % "test->testkit")

lazy val viewer = (project in file("examples/viewer"))
  .settings(exampleSettings)
  .dependsOn(engine % "compile;test->testkit", remote)

lazy val yard = (project in file("examples/yard"))
  .settings(exampleSettings)
  .dependsOn(engine % "compile;test->testkit")

lazy val city = (project in file("examples/city"))
  .settings(exampleSettings)
  .settings(
    Compile / run / mainClass := Some("me.kright.prostor.examples.city.city"),
  )
  .dependsOn(scenery % "compile;test->testkit", osm % "compile;test->testkit", engine % "compile;test->testkit", nature)

// programs of a file or two, each with a command of its own below; the listings of all documents are compiled by its suites
lazy val small = (project in file("examples/small"))
  .settings(exampleSettings)
  .settings(
    Compile / run / mainClass := Some("me.kright.prostor.examples.hello"),
    libraryDependencies ++= Seq("pga3dphysics", "physics1d").map(library => "me.kright" %% s"gametools-$library" % gametoolsVersion),
  )
  .dependsOn(engine % "compile;test->testkit", scenery % "compile;test->testkit", osm, sound, acoustics, islands % Test, nature % Test, remote % Test, stars % Test, tracks % Test, voices % Test)

// `sbt hello`, `sbt "evening .tools/models/Lantern"`
Seq("hello", "evening", "spheres", "spheresByHand", "gallery", "handles", "screens", "bell", "siren", "headphones", "walls", "hills", "fly", "looks", "turbines", "harbour", "quarter", "drive")
  .flatMap(name => addCommandAlias(name, s"small/runMain me.kright.prostor.examples.$name"))

lazy val editor = (project in file("examples/editor"))
  .settings(exampleSettings)
  .settings(
    name := "prostor-editor",
    // for a program that gives it readers of its own; not to a public repository, for from there nothing can be taken back
    publishLocal / skip := false,
    publishM2 / skip := false,
    description := "Looks at models as Prostor draws them, and builds scenes of them that a game reads in one line.",
    suitesIn(jvms = 4),
  )
  .dependsOn(engine % "compile;test->testkit", stars, remote % "compile;test->testkit")

// scenes that are drawn and timed before a commit, by `tools/bench`; it stands on the helpers of the tests too
lazy val bench = project
  .settings(commonSettings)
  .settings(
    name := "prostor-bench",
    publish / skip := true,
  )
  .dependsOn(small, street % "compile->compile,testkit;runtime->runtime", islands, nature % "compile->compile,testkit;runtime->runtime", tracks, scene % "compile->testkit", importer % "compile->testkit", light)
