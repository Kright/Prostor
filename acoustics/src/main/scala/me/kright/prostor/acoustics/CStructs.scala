package me.kright.prostor.acoustics

import java.lang.foreign.ValueLayout.{ADDRESS, JAVA_FLOAT, JAVA_INT}
import java.lang.foreign.{MemoryLayout, StructLayout}
import scala.collection.immutable.ArraySeq

/** Structures of phonon.h, by the rules of C; `CStructsSuite` compares them with what the compilers have seen. */
private[acoustics] object CStructs {
  val contextSettings: StructLayout = struct("IPLContextSettings",
    "version" -> JAVA_INT, "logCallback" -> ADDRESS, "allocateCallback" -> ADDRESS, "freeCallback" -> ADDRESS, "simdLevel" -> JAVA_INT, "flags" -> JAVA_INT)
  val audioSettings: StructLayout = struct("IPLAudioSettings", "samplingRate" -> JAVA_INT, "frameSize" -> JAVA_INT)
  val hrtfSettings: StructLayout = struct("IPLHRTFSettings",
    "type" -> JAVA_INT, "sofaFileName" -> ADDRESS, "sofaData" -> ADDRESS, "sofaDataSize" -> JAVA_INT, "volume" -> JAVA_FLOAT, "normType" -> JAVA_INT)
  val audioBuffer: StructLayout = struct("IPLAudioBuffer", "numChannels" -> JAVA_INT, "numSamples" -> JAVA_INT, "data" -> ADDRESS)
  val binauralSettings: StructLayout = struct("IPLBinauralEffectSettings", "hrtf" -> ADDRESS)
  val binauralParams: StructLayout = struct("IPLBinauralEffectParams",
    "direction" -> MemoryLayout.sequenceLayout(3, JAVA_FLOAT), "interpolation" -> JAVA_INT, "spatialBlend" -> JAVA_FLOAT, "hrtf" -> ADDRESS, "peakDelays" -> ADDRESS)


  private val bands = MemoryLayout.sequenceLayout(3, JAVA_FLOAT)
  private val vector = MemoryLayout.sequenceLayout(3, JAVA_FLOAT)
  val axes: StructLayout = struct("IPLCoordinateSpace3", "right" -> vector, "up" -> vector, "ahead" -> vector, "origin" -> vector)
  val sceneSettings: StructLayout = struct("IPLSceneSettings",
    "type" -> JAVA_INT, "closestHitCallback" -> ADDRESS, "anyHitCallback" -> ADDRESS, "batchedClosestHitCallback" -> ADDRESS, "batchedAnyHitCallback" -> ADDRESS,
    "userData" -> ADDRESS, "embreeDevice" -> ADDRESS, "radeonRaysDevice" -> ADDRESS)
  val material: StructLayout = struct("IPLMaterial", "absorption" -> bands, "scattering" -> JAVA_FLOAT, "transmission" -> bands)
  val staticMeshSettings: StructLayout = struct("IPLStaticMeshSettings",
    "numVertices" -> JAVA_INT, "numTriangles" -> JAVA_INT, "numMaterials" -> JAVA_INT, "vertices" -> ADDRESS, "triangles" -> ADDRESS, "materialIndices" -> ADDRESS, "materials" -> ADDRESS)
  val shadow: StructLayout = struct("IPLShadow",
    "listener" -> vector, "source" -> vector, "placed" -> JAVA_INT, "seen" -> JAVA_INT, "transmission" -> bands, "mesh" -> JAVA_INT)
  val flight: StructLayout = struct("IPLFlight", "share" -> JAVA_FLOAT, "energy" -> bands, "place" -> vector, "squares" -> MemoryLayout.sequenceLayout(6, JAVA_FLOAT))

  val simulationSettings: StructLayout = struct("IPLSimulationSettings",
    "flags" -> JAVA_INT, "sceneType" -> JAVA_INT, "reflectionType" -> JAVA_INT, "maxNumOcclusionSamples" -> JAVA_INT, "maxNumRays" -> JAVA_INT, "numDiffuseSamples" -> JAVA_INT,
    "maxDuration" -> JAVA_FLOAT, "maxOrder" -> JAVA_INT, "maxNumSources" -> JAVA_INT, "numThreads" -> JAVA_INT, "rayBatchSize" -> JAVA_INT, "numVisSamples" -> JAVA_INT,
    "samplingRate" -> JAVA_INT, "frameSize" -> JAVA_INT, "openCLDevice" -> ADDRESS, "radeonRaysDevice" -> ADDRESS, "tanDevice" -> ADDRESS)
  val sharedInputs: StructLayout = struct("IPLSimulationSharedInputs",
    "listener" -> axes, "numRays" -> JAVA_INT, "numBounces" -> JAVA_INT, "duration" -> JAVA_FLOAT, "order" -> JAVA_INT, "irradianceMinDistance" -> JAVA_FLOAT,
    "pathingVisCallback" -> ADDRESS, "pathingUserData" -> ADDRESS)
  val sourceSettings: StructLayout = struct("IPLSourceSettings", "flags" -> JAVA_INT)
  private val distanceModel = struct("IPLDistanceAttenuationModel", "type" -> JAVA_INT, "minDistance" -> JAVA_FLOAT, "callback" -> ADDRESS, "userData" -> ADDRESS, "dirty" -> JAVA_INT)
  private val airModel = struct("IPLAirAbsorptionModel", "type" -> JAVA_INT, "coefficients" -> bands, "callback" -> ADDRESS, "userData" -> ADDRESS, "dirty" -> JAVA_INT)
  private val directivity = struct("IPLDirectivity", "dipoleWeight" -> JAVA_FLOAT, "dipolePower" -> JAVA_FLOAT, "callback" -> ADDRESS, "userData" -> ADDRESS)
  private val sphere = struct("IPLSphere", "center" -> vector, "radius" -> JAVA_FLOAT)
  private val bakedIdentifier = struct("IPLBakedDataIdentifier", "type" -> JAVA_INT, "variation" -> JAVA_INT, "endpointInfluence" -> sphere)
  val sourceInputs: StructLayout = struct("IPLSimulationInputs",
    "flags" -> JAVA_INT, "directFlags" -> JAVA_INT, "source" -> axes, "distanceAttenuationModel" -> distanceModel, "airAbsorptionModel" -> airModel, "directivity" -> directivity,
    "occlusionType" -> JAVA_INT, "occlusionRadius" -> JAVA_FLOAT, "numOcclusionSamples" -> JAVA_INT, "reverbScale" -> bands, "hybridReverbTransitionTime" -> JAVA_FLOAT,
    "hybridReverbOverlapPercent" -> JAVA_FLOAT, "baked" -> JAVA_INT, "bakedDataIdentifier" -> bakedIdentifier, "pathingProbes" -> ADDRESS, "visRadius" -> JAVA_FLOAT,
    "visThreshold" -> JAVA_FLOAT, "visRange" -> JAVA_FLOAT, "pathingOrder" -> JAVA_INT, "enableValidation" -> JAVA_INT, "findAlternatePaths" -> JAVA_INT,
    "numTransmissionRays" -> JAVA_INT, "deviationModel" -> ADDRESS)
  val echoSettings: StructLayout = struct("IPLReflectionEffectSettings", "type" -> JAVA_INT, "irSize" -> JAVA_INT, "numChannels" -> JAVA_INT)
  val echoParams: StructLayout = struct("IPLReflectionEffectParams",
    "type" -> JAVA_INT, "ir" -> ADDRESS, "reverbTimes" -> bands, "eq" -> bands, "delay" -> JAVA_INT, "numChannels" -> JAVA_INT, "irSize" -> JAVA_INT, "tanDevice" -> ADDRESS, "tanSlot" -> JAVA_INT)
  private val directParams = struct("IPLDirectEffectParams",
    "flags" -> JAVA_INT, "transmissionType" -> JAVA_INT, "distanceAttenuation" -> JAVA_FLOAT, "airAbsorption" -> bands, "directivity" -> JAVA_FLOAT, "occlusion" -> JAVA_FLOAT, "transmission" -> bands)
  private val pathParams = struct("IPLPathEffectParams",
    "eqCoeffs" -> bands, "shCoeffs" -> ADDRESS, "order" -> JAVA_INT, "binaural" -> JAVA_INT, "hrtf" -> ADDRESS, "listener" -> axes, "normalizeEQ" -> JAVA_INT)
  val sourceOutputs: StructLayout = struct("IPLSimulationOutputs", "direct" -> directParams, "reflections" -> echoParams, "pathing" -> pathParams)

  val all: ArraySeq[StructLayout] = ArraySeq(contextSettings, audioSettings, hrtfSettings, audioBuffer, binauralSettings, binauralParams,
    axes, sceneSettings, material, staticMeshSettings, shadow, flight, simulationSettings, sharedInputs, sourceSettings, distanceModel, airModel, directivity, sphere, bakedIdentifier, sourceInputs,
    echoSettings, echoParams, directParams, pathParams, sourceOutputs)

  extension (struct: StructLayout) def offset(field: String): Long = struct.byteOffset(MemoryLayout.PathElement.groupElement(field))

  private def struct(name: String, fields: (String, MemoryLayout)*): StructLayout = {
    val members = ArraySeq.newBuilder[MemoryLayout]
    var size = 0L
    def alignTo(bytes: Long): Unit = if (size % bytes != 0) {
      members += MemoryLayout.paddingLayout(bytes - size % bytes)
      size += bytes - size % bytes
    }
    for ((field, layout) <- fields) {
      alignTo(layout.byteAlignment)
      members += layout.withName(field)
      size += layout.byteSize
    }
    alignTo(fields.map((_, layout) => layout.byteAlignment).max)
    MemoryLayout.structLayout(members.result()*).withName(name)
  }
}
