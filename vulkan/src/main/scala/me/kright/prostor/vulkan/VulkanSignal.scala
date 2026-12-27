package me.kright.prostor.vulkan

import org.lwjgl.vulkan.EXTSwapchainColorspace.{VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT, VK_COLOR_SPACE_HDR10_ST2084_EXT}
import org.lwjgl.vulkan.KHRSurface.VK_COLOR_SPACE_SRGB_NONLINEAR_KHR

/** What the numbers in an image for a screen mean: the transfer, the primaries and the bits.
 *
 * @param format     of an image a program draws for it
 * @param colorSpace `VK_COLOR_SPACE_…`
 * @param inWindow   formats the images of a window may have for it, the best first */
enum VulkanSignal(val format: VulkanFormat, val colorSpace: Int, val inWindow: VulkanFormat*) derives CanEqual {
  /** of the brightest white the screen shows now, whatever that is in cd/m²; every window takes it */
  case Srgb8 extends VulkanSignal(VulkanFormat.Rgba8, VK_COLOR_SPACE_SRGB_NONLINEAR_KHR, VulkanFormat.Bgra8, VulkanFormat.Rgba8)
  /** the same, a quarter of the step */
  case Srgb10 extends VulkanSignal(VulkanFormat.Rgb10A2, VK_COLOR_SPACE_SRGB_NONLINEAR_KHR, VulkanFormat.Rgb10A2, VulkanFormat.Bgr10A2)
  /** cd/m² by the curve PQ of SMPTE ST 2084, primaries of Rec. 2020 */
  case Hdr10 extends VulkanSignal(VulkanFormat.Rgb10A2, VK_COLOR_SPACE_HDR10_ST2084_EXT, VulkanFormat.Rgb10A2, VulkanFormat.Bgr10A2)
  /** light as it is, 1 for 80 cd/m², primaries of sRGB */
  case ScRgb extends VulkanSignal(VulkanFormat.Rgba16Float, VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT, VulkanFormat.Rgba16Float)

  def isHdr: Boolean = this == Hdr10 || this == ScRgb

  /** throws where a pass into `targets` cannot hold it: what is drawn over a finished picture is encoded already */
  def requireIn(targets: VulkanTargetFormats, who: String): Unit = {
    val holds = targets.colors.nonEmpty && (targets.colors(0) match {
      case VulkanFormat.Rgb10A2 | VulkanFormat.Bgr10A2 => this != ScRgb
      case VulkanFormat.Rgba8 | VulkanFormat.Bgra8 => !isHdr
      case VulkanFormat.Rgba16Float => isHdr
      case _ => false
    })
    // `require` would make an object of its message every frame
    if (!holds) throw new IllegalArgumentException(s"$who: drawn into $targets as $this, and its colours are encoded for a display: it goes into $format, over a picture after its tone")
  }
}


object VulkanSignal {
  /** `toSrgb` and its reverse for a light of the brightest white; `hdrSignal(signal, nits)` for cd/m² in the primaries of sRGB, `signal` being the
   * `ordinal` of one that [[VulkanSignal.isHdr]]; `pageSignal(signal, code, paper)` for a colour of a page, whose white is `paper`, on a screen of any */
  val glsl: String =
    s"""const int firstHdrSignal = ${Hdr10.ordinal};
       |
       |vec3 toSrgb(vec3 light) {
       |  return mix(12.92 * light, 1.055 * pow(light, vec3(1.0 / 2.4)) - 0.055, greaterThan(light, vec3(0.0031308)));
       |}
       |
       |vec3 fromSrgb(vec3 code) {
       |  return mix(code / 12.92, pow((code + 0.055) / 1.055, vec3(2.4)), greaterThan(code, vec3(0.04045)));
       |}
       |
       |vec3 pq(vec3 nits) {
       |  vec3 power = pow(clamp(nits / 10000.0, 0.0, 1.0), vec3(2610.0 / 16384.0));
       |  return pow((3424.0 / 4096.0 + 2413.0 / 128.0 * power) / (1.0 + 2392.0 / 128.0 * power), vec3(2523.0 / 32.0));
       |}
       |
       |vec3 hdrSignal(int signal, vec3 nits) {
       |  // of Rec. 709 in Rec. 2020 (ITU-R BT.2087)
       |  const mat3 wide = mat3(0.627404, 0.069097, 0.016391, 0.329283, 0.919540, 0.088013, 0.043313, 0.011362, 0.895595);
       |  return signal == ${ScRgb.ordinal} ? max(nits, 0.0) / 80.0 : pq(wide * nits);
       |}
       |
       |vec3 pageSignal(int signal, vec3 code, float paper) {
       |  if (signal < firstHdrSignal && paper == 1.0) return code;
       |  vec3 light = fromSrgb(code) * paper;
       |  return signal < firstHdrSignal ? toSrgb(light) : hdrSignal(signal, light);
       |}
       |""".stripMargin
}
