import sbt.*
import sbt.Keys.*

/** `src/testkit` of a module: what its suites and those of other modules share, compiled between `src/main` and `src/test`. With `test->testkit` a module gets the
  * helpers of another and does not wait for its suites. */
object TestKitPlugin extends AutoPlugin {
  object autoImport {
    val TestKit: Configuration = Configuration.of("TestKit", "testkit").extend(Runtime)
    // the plugin that IntelliJ reads a build with has this key; it takes what is not of `Test` itself for sources of a program
    val intellijTestConfigurations: SettingKey[Seq[Configuration]] = SettingKey("ssTestConfigurations", "folders of tests for IntelliJ", KeyRanks.Invisible)
  }

  import autoImport.*

  private val TestOverKit = Test.extend(TestKit)
  // sbt takes a classpath by a configuration of its own, which extends its own `Test`
  private val TestInternalOverKit = Configurations.TestInternal.extend(TestOverKit)

  override def requires: Plugins = plugins.JvmPlugin

  override def trigger: PluginTrigger = allRequirements

  override def projectConfigurations: Seq[Configuration] = Seq(TestKit)

  override def projectSettings: Seq[Setting[?]] = inConfig(TestKit)(Defaults.configSettings) ++ Seq(
    ivyConfigurations := ivyConfigurations.value.map {
      case Test => TestOverKit
      case Configurations.TestInternal => TestInternalOverKit
      case other => other
    },
    Test / internalConfigurationMap := (_ => TestInternalOverKit),
  )
}
