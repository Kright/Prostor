package me.kright.prostor.tone

import me.kright.prostor.vulkan.VulkanSignal
import org.scalatest.funsuite.AnyFunSuite

class ScreenSuite extends AnyFunSuite {
  private val corrected = Screen(VulkanSignal.Hdr10, white = 180, peak = 950.5, black = 0.02, gamma = 1.1, saturation = 0.9, red = 0.98, green = 0.97, blue = 1)

  test("the text of a screen is read back as the same screen; what is not named is neutral, unknown names are passed over") {
    assert(Screen.parse(corrected.text) == corrected)
    assert(Screen.parse(Screen.neutral.text) == Screen())
    assert(Screen.parse("") == Screen() && Screen.parse("white = 120\n# a note\ncontrast = 3") == Screen(white = 120))
  }

  test("numbers that are no screen are refused by name, NaN too") {
    def refused(name: String)(make: => Screen): Unit = assert(intercept[IllegalArgumentException](make).getMessage.nn.startsWith(s"a screen: $name"))

    refused("white")(Screen(white = Double.NaN))
    refused("white")(Screen(white = 0))
    refused("peak")(Screen(peak = 11_000, white = 1000))
    refused("peak of white")(Screen(white = 203, peak = 20))
    refused("black of white")(Screen(black = 30))
    refused("gamma")(Screen(gamma = 0))
    refused("saturation")(Screen(saturation = 1.2))
    refused("blue")(Screen(blue = 1.01))
    refused("gamma")(Screen.parse("gamma = much"))
    refused("signal")(Screen.parse("signal = Hdr12"))
  }

  test("sent as another signal a screen keeps its corrections; from HDR to sRGB and back its peak is white, for nobody knows it") {
    val sent = corrected.sent(VulkanSignal.Srgb8)
    assert(sent == corrected.copy(signal = VulkanSignal.Srgb8, peak = 180) && sent.headroom == 1)
    assert(corrected.sent(VulkanSignal.ScRgb) == corrected.copy(signal = VulkanSignal.ScRgb))
    assert(corrected.sent(VulkanSignal.Hdr10) == corrected)
    assert(Screen(white = 100).sent(VulkanSignal.Srgb10).headroom == 2.03)
    assert(Screen(white = 100).sent(VulkanSignal.Hdr10).headroom == 1)
  }
}
