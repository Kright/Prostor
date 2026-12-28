package me.kright.prostor.acoustics

import me.kright.prostor.natives.{NativesException, NativesFolder}

import java.lang.foreign.ValueLayout.{ADDRESS, JAVA_FLOAT, JAVA_INT}
import java.lang.foreign.{Arena, FunctionDescriptor, Linker, MemoryLayout, MemorySegment, SymbolLookup}
import java.lang.invoke.MethodHandle
import java.nio.file.{Files, Path, StandardCopyOption}
import scala.util.Using

/** Our build of Steam Audio, those of its calls that we need. */
private[acoustics] object PhononLibrary {
  /** The version of Steam Audio and the number of our build of it. It names the folder of the unpacked library, so another library has another number. */
  val build: String = "4.8.1-5"
  /** STEAMAUDIO_VERSION of its headers */
  inline val version = 0x40801
  /** of Java: a library in place of ours, by its file */
  private inline val pathProperty = "prostor.phonon.path"

  private val linker = Linker.nativeLinker()
  private val library = SymbolLookup.libraryLookup(file(), Arena.global())

  val contextCreate: MethodHandle = function("iplContextCreate", JAVA_INT, ADDRESS, ADDRESS)
  val hrtfCreate: MethodHandle = function("iplHRTFCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  val binauralCreate: MethodHandle = function("iplBinauralEffectCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  val binauralApply: MethodHandle = function("iplBinauralEffectApply", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  val binauralReset: MethodHandle = procedure("iplBinauralEffectReset")
  val binauralRelease: MethodHandle = procedure("iplBinauralEffectRelease")
  val hrtfRelease: MethodHandle = procedure("iplHRTFRelease")
  val contextRelease: MethodHandle = procedure("iplContextRelease")

  val sceneCreate: MethodHandle = function("iplSceneCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)
  val sceneCommit: MethodHandle = procedure("iplSceneCommit")
  val sceneRelease: MethodHandle = procedure("iplSceneRelease")
  val meshCreate: MethodHandle = function("iplStaticMeshCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)
  val meshAdd: MethodHandle = procedure("iplStaticMeshAdd", ADDRESS, ADDRESS)
  val meshRemove: MethodHandle = procedure("iplStaticMeshRemove", ADDRESS, ADDRESS)
  val meshRelease: MethodHandle = procedure("iplStaticMeshRelease")
  /** ours */
  val sceneGetShadow: MethodHandle = procedure("iplSceneGetShadow", ADDRESS, ADDRESS, ADDRESS, JAVA_FLOAT, JAVA_INT, ADDRESS, ADDRESS)

  val simulatorCreate: MethodHandle = function("iplSimulatorCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)
  val simulatorSetScene: MethodHandle = procedure("iplSimulatorSetScene", ADDRESS, ADDRESS)
  val simulatorSetSharedInputs: MethodHandle = procedure("iplSimulatorSetSharedInputs", ADDRESS, JAVA_INT, ADDRESS)
  val simulatorCommit: MethodHandle = procedure("iplSimulatorCommit")
  val simulatorRunReflections: MethodHandle = procedure("iplSimulatorRunReflections")
  /** ours, both */
  val simulatorGetFlights: MethodHandle = function("iplSimulatorGetFlights", JAVA_FLOAT, ADDRESS, JAVA_INT, ADDRESS)
  val sourceGetEnergies: MethodHandle = procedure("iplSourceGetEnergies", ADDRESS, JAVA_INT, ADDRESS)
  val simulatorRelease: MethodHandle = procedure("iplSimulatorRelease")
  val sourceCreate: MethodHandle = function("iplSourceCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS)
  val sourceAdd: MethodHandle = procedure("iplSourceAdd", ADDRESS, ADDRESS)
  val sourceRemove: MethodHandle = procedure("iplSourceRemove", ADDRESS, ADDRESS)
  val sourceSetInputs: MethodHandle = procedure("iplSourceSetInputs", ADDRESS, JAVA_INT, ADDRESS)
  val sourceGetOutputs: MethodHandle = procedure("iplSourceGetOutputs", ADDRESS, JAVA_INT, ADDRESS)
  val sourceRelease: MethodHandle = procedure("iplSourceRelease")
  val echoCreate: MethodHandle = function("iplReflectionEffectCreate", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  val echoApply: MethodHandle = function("iplReflectionEffectApply", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
  val echoReset: MethodHandle = procedure("iplReflectionEffectReset")
  val echoRelease: MethodHandle = procedure("iplReflectionEffectRelease")

  private def function(name: String, result: MemoryLayout, arguments: MemoryLayout*): MethodHandle =
    linker.downcallHandle(library.findOrThrow(name), FunctionDescriptor.of(result, arguments*))

  private def procedure(name: String): MethodHandle = procedure(name, ADDRESS)

  private def procedure(name: String, arguments: MemoryLayout*): MethodHandle =
    linker.downcallHandle(library.findOrThrow(name), FunctionDescriptor.ofVoid(arguments*))

  /** unpacked once for all processes of the user */
  private def file(): Path = {
    val named = System.getProperty(pathProperty)
    if (named != null) return Path.of(named)

    val isWindows = System.getProperty("os.name").nn.startsWith("Windows")
    val (system, name) = if (isWindows) ("windows", "phonon.dll") else ("linux", "libphonon.so")
    val packed = getClass.getResourceAsStream(s"/$system/x64/me/kright/prostor/acoustics/$name")
    if (packed == null) {
      val version = Option(getClass.getPackage.nn.getImplementationVersion).getOrElse("<that of Prostor>")
      throw NativesException("me.kright", s"prostor-acoustics-natives-$system", version, classifier = None, new java.io.FileNotFoundException(name))
    }
    Using.resource(packed) { bytes =>
      val folder = NativesFolder.of(s"phonon-$build", pathProperty)
      val unpacked = folder.resolve(name)
      if (!Files.exists(unpacked)) {
        val part = Files.createTempFile(folder, name, ".part")
        Files.copy(bytes, part, StandardCopyOption.REPLACE_EXISTING)
        Files.move(part, unpacked, StandardCopyOption.ATOMIC_MOVE)
      }
      unpacked
    }
  }
}
