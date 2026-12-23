import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LzxMsiTest {
  @Test
  fun onlyTheCabinetsCompressionChangesInTheInstallerTemplate() {
    assertEquals(
      """
      <Product UpgradeCode="$(var.JpProductUpgradeCode)">
        <Media CompressionLevel="high" Id="1" Cabinet="Data.cab" EmbedCab="yes" />
        <Upgrade Id="$(var.JpProductUpgradeCode)"/>
      </Product>
      """,
      withLzxCabinet(
        """
      <Product UpgradeCode="$(var.JpProductUpgradeCode)">
        <Media Id="1" Cabinet="Data.cab" EmbedCab="yes" />
        <Upgrade Id="$(var.JpProductUpgradeCode)"/>
      </Product>
      """,
      ),
    )
  }

  @Test
  fun aTemplateWhoseCabinetTheJdkChangedIsRefused() {
    val changedTemplates = listOf(
      """<Product><MediaTemplate EmbedCab="yes" /></Product>""",
      """<Product><Media Id="1" Cabinet="a.cab" /><Media Id="2" Cabinet="b.cab" /></Product>""",
      """<Product><Media Id="1" Cabinet="Data.cab" CompressionLevel="mszip" /></Product>""",
    )

    changedTemplates.forEach { template ->
      assertFailsWith<IllegalStateException>(template) { withLzxCabinet(template) }
    }
  }
}
