package me.kright.prostor.vulkan

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.natives.LwjglNatives
import org.lwjgl.PointerBuffer
import org.lwjgl.system.{Library, MemoryStack, MemoryUtil}
import org.lwjgl.vulkan.EXTDebugUtils.*
import org.lwjgl.vulkan.EXTLayerSettings.{VK_EXT_LAYER_SETTINGS_EXTENSION_NAME, VK_LAYER_SETTING_TYPE_BOOL32_EXT}
import org.lwjgl.vulkan.EXTSwapchainColorspace.VK_EXT_SWAPCHAIN_COLOR_SPACE_EXTENSION_NAME
import org.lwjgl.vulkan.EXTValidationFeatures.{VK_EXT_VALIDATION_FEATURES_EXTENSION_NAME, VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT}
import org.lwjgl.vulkan.KHRSurface.VK_KHR_SURFACE_EXTENSION_NAME
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VK13.VK_API_VERSION_1_3
import org.lwjgl.vulkan.*

import java.nio.ByteBuffer
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** @param extensions those that were asked for
 * @param make       null with `foreign`, as `appName` */
final class VulkanInstance private(appName: String | Null,
                                   val validation: VulkanValidation,
                                   val extensions: ArraySeq[String],
                                   make: ((VkInstanceCreateInfo, PointerBuffer) => Int) | Null,
                                   foreign: VkInstance | Null) extends AutoCloseable {
  /** @param validation throws what [[VulkanInstance.refusal]] says
   * @param extensions of the instance, those of a window's surface among them
   * @param make       who calls Vulkan: OpenXR has a function of its own for it */
  def this(appName: String,
           validation: VulkanValidation,
           extensions: ArraySeq[String] = ArraySeq.empty,
           make: (VkInstanceCreateInfo, PointerBuffer) => Int = vkCreateInstance(_, null, _)) = this(appName, validation, extensions, make, foreign = null)

  VulkanInstance.requireLoader()
  if (foreign == null) VulkanDriverKeeper.keep()

  /** of the loader and the drivers; for a foreign instance those it was made with */
  private val present = if (foreign == null) VulkanInstance.extensionNames(layer = null) else extensions

  /** VK_EXT_debug_utils, without the layer too: names of objects, labels of commands, messages */
  val hasDebugUtils: Boolean = present.contains(VK_EXT_DEBUG_UTILS_EXTENSION_NAME)

  private val layer = if (foreign != null) VulkanInstance.noLayer else VulkanInstance.layerFor(validation)

  /** of the validation layer, to compare with `VK_MAKE_API_VERSION`; 0 with [[VulkanValidation.Off]] and for a foreign instance */
  val layerVersion: Int = layer.version

  /** a line for the log of the program: the validation layer is an old one and checks less than [[validation]] says; else null */
  val lessValidation: String | Null = if (!layer.isOld) null else {
    s"${VulkanInstance.validationLayer} ${VulkanInstance.versionText(layer.version)} is old and checks less than a newer one: fewer barriers, and none of a cleared buffer " +
      "or of a depth that is resolved, where it is wrong. A newer one is taken from the directory of its manifest in VK_ADD_LAYER_PATH"
  }

  private val scope = new CloseableScope

  val messages: VulkanMessages = scope(new VulkanMessages(layer.isOld))

  val vk: VkInstance = if (foreign != null) foreign else scope.closeOnFailure(create())
  if (foreign == null) scope.onClose(vkDestroyInstance(vk, null))

  if (hasDebugUtils && (foreign == null || validation != VulkanValidation.Off)) scope.closeOnFailure {
    val messenger = VulkanCall.handle("vkCreateDebugUtilsMessengerEXT") { (stack, handle) =>
      vkCreateDebugUtilsMessengerEXT(vk, messages.createInfo(stack), null, handle)
    }
    scope.onClose(vkDestroyDebugUtilsMessengerEXT(vk, messenger, null))
  }

  /** the discrete ones first */
  val devices: ArraySeq[VulkanPhysicalDevice] = scope.closeOnFailure {
    val found = VulkanCall.list("vkEnumeratePhysicalDevices", MemoryUtil.memAllocPointer(_))(vkEnumeratePhysicalDevices(vk, _, _)) { (handles, i) =>
      new VulkanPhysicalDevice(this, new VkPhysicalDevice(handles.get(i), vk))
    }
    found.sortBy(device => if (device.discrete) 0 else 1)
  }

  /** throws the messages nobody has thrown yet, once all is closed */
  override def close(): Unit = {
    scope.close()
    messages.throwKept()
  }

  private def create(): VkInstance = Using.resource(MemoryStack.stackPush()) { stack =>
    val validated = validation != VulkanValidation.Off
    // without it windows tell of sRGB alone
    val hasColorSpaces = extensions.contains(VK_KHR_SURFACE_EXTENSION_NAME) && present.contains(VK_EXT_SWAPCHAIN_COLOR_SPACE_EXTENSION_NAME)
    val names = extensions ++
      Option.when(hasColorSpaces)(VK_EXT_SWAPCHAIN_COLOR_SPACE_EXTENSION_NAME) ++
      Option.when(hasDebugUtils)(VK_EXT_DEBUG_UTILS_EXTENSION_NAME) ++
      Option.when(validated)(if (layer.isOld) VK_EXT_VALIDATION_FEATURES_EXTENSION_NAME else VK_EXT_LAYER_SETTINGS_EXTENSION_NAME)

    val application = VkApplicationInfo.calloc(stack).sType$Default()
      .pApplicationName(stack.UTF8(appName))
      .apiVersion(VK_API_VERSION_1_3)
    val info = VkInstanceCreateInfo.calloc(stack).sType$Default()
      .pApplicationInfo(application)
      .ppEnabledExtensionNames(VulkanInstance.pointersTo(names.distinct, stack))
    if (validated) {
      info.ppEnabledLayerNames(stack.pointers(stack.UTF8(VulkanInstance.validationLayer)))
      if (layer.isOld) info.pNext(validationFeatures(stack)) else info.pNext(layerSettings(stack))
    }
    // for the messages of the creation itself
    if (hasDebugUtils) info.pNext(messages.createInfo(stack))

    val handle = stack.mallocPointer(1)
    VulkanCall.check(make.nn(info, handle), "vkCreateInstance")
    new VkInstance(handle.get(0), info)
  }

  private def layerSettings(stack: MemoryStack): VkLayerSettingsCreateInfoEXT = {
    val settings = VkLayerSettingEXT.calloc(validation.settings.length, stack)
    for (((name, value), i) <- validation.settings.zipWithIndex) {
      settings.get(i)
        .pLayerName(stack.UTF8(VulkanInstance.validationLayer))
        .pSettingName(stack.UTF8(name))
        .`type`(VK_LAYER_SETTING_TYPE_BOOL32_EXT)
        .valueCount(1)
        .pValues(stack.malloc(4).putInt(0, if (value) VK_TRUE else VK_FALSE))
    }
    VkLayerSettingsCreateInfoEXT.calloc(stack).sType$Default().pSettings(settings)
  }

  /** for a layer without settings */
  private def validationFeatures(stack: MemoryStack): VkValidationFeaturesEXT =
    VkValidationFeaturesEXT.calloc(stack).sType$Default().pEnabledValidationFeatures(stack.ints(VK_VALIDATION_FEATURE_ENABLE_SYNCHRONIZATION_VALIDATION_EXT))
}


object VulkanInstance {
  inline val validationLayer = "VK_LAYER_KHRONOS_validation"

  /** An instance made by somebody else and closed by them after this one.
   *
   * @param validation as they have set the layer up. Its messages, those about them too, are thrown here as well; with
   *                   [[VulkanValidation.Off]] they alone hear them */
  def foreign(vk: VkInstance, validation: VulkanValidation = VulkanValidation.Off): VulkanInstance = {
    val version = vk.getCapabilities.apiVersion
    if (version < VK_API_VERSION_1_3) {
      throw new VulkanException(s"the foreign instance was made for Vulkan ${versionText(version)}, `apiVersion` of its VkApplicationInfo must be 1.3 at least")
    }
    val extensions = enabledIn(vk.getCapabilities)
    if (validation != VulkanValidation.Off && !extensions.contains(VK_EXT_DEBUG_UTILS_EXTENSION_NAME)) {
      throw new VulkanException(s"the foreign instance was made without $VK_EXT_DEBUG_UTILS_EXTENSION_NAME, so nothing here would hear its validation layer")
    }
    new VulkanInstance(appName = null, validation, extensions, make = null, foreign = vk)
  }

  /** the extensions an instance or a device was made with: LWJGL keeps them in fields of their names */
  private[vulkan] def enabledIn(capabilities: VKCapabilitiesInstance | VKCapabilitiesDevice): ArraySeq[String] = {
    capabilities.getClass.getFields.iterator
      .filter(field => field.getName.startsWith("VK_") && field.getBoolean(capabilities))
      .map(_.getName)
      .to(ArraySeq)
  }

  /** @param layer null for those of the loader and the drivers */
  def extensionNames(layer: String | Null): ArraySeq[String] = {
    VulkanCall.list("vkEnumerateInstanceExtensionProperties", VkExtensionProperties.malloc(_)) { (count, properties) =>
      vkEnumerateInstanceExtensionProperties(layer: CharSequence | Null, count, properties)
    }((properties, i) => properties.get(i).extensionNameString())
  }

  def pointersTo(names: Iterable[String], stack: MemoryStack): PointerBuffer = {
    val pointers = stack.mallocPointer(names.size)
    names.foreach(name => pointers.put(stack.UTF8(name)))
    pointers.flip()
  }

  /** Why an instance with this validation cannot be made on this machine, in the words the constructor throws; null if the loader knows no reason. It makes no instance:
   * for a game that starts without validation rather than not at all */
  def refusal(validation: VulkanValidation): String | Null = {
    try {
      requireLoader()
      layerFor(validation)
      null
    } catch { case e: VulkanException => e.getMessage }
  }

  private val noLayer = (version = 0, isOld = false)

  /** an old one has no VK_EXT_layer_settings: that of Ubuntu 24.04, 1.3.275 */
  private def layerFor(validation: VulkanValidation): (version: Int, isOld: Boolean) = {
    if (validation == VulkanValidation.Off) return noLayer

    val layers = VulkanCall.list("vkEnumerateInstanceLayerProperties", VkLayerProperties.malloc(_))(vkEnumerateInstanceLayerProperties(_, _)) {
      (properties, i) => (name = properties.get(i).layerNameString(), version = properties.get(i).specVersion())
    }
    val layer = layers.find(_.name == validationLayer).getOrElse {
      throw new VulkanException(s"validation is asked for and $validationLayer is not installed: install the package of validation layers " +
        "or name the directory of its manifest in VK_ADD_LAYER_PATH")
    }
    val extensions = extensionNames(validationLayer)
    val isOld = !extensions.contains(VK_EXT_LAYER_SETTINGS_EXTENSION_NAME)
    // with the checks inside shaders the old one tells limits of the device below 0
    if (isOld && (validation != VulkanValidation.Core || !extensions.contains(VK_EXT_VALIDATION_FEATURES_EXTENSION_NAME))) {
      throw new VulkanException(s"$validationLayer ${versionText(layer.version)} is too old for VulkanValidation.$validation, it has no $VK_EXT_LAYER_SETTINGS_EXTENSION_NAME: " +
        "take a newer one and name the directory of its manifest in VK_ADD_LAYER_PATH")
    }
    (version = layer.version, isOld = isOld)
  }

  def versionText(version: Int): String =
    s"${VK_API_VERSION_MAJOR(version)}.${VK_API_VERSION_MINOR(version)}.${VK_API_VERSION_PATCH(version)}"

  private def requireLoader(): Unit = {
    LwjglNatives.load("lwjgl", classOf[Library])
    try VK.getFunctionProvider() catch {
      case e: LinkageError =>
        throw new VulkanException("no loader of Vulkan: install libvulkan.so.1 (Linux) or a driver that brings vulkan-1.dll (Windows)", e)
    }
  }
}
