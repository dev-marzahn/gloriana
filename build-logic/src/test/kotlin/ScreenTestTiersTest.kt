import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenTestTiersTest {
  @Test
  fun onlyUnmarkedTestsThatDrawAreFound() {
    val classpath = System.getProperty("java.class.path").split(File.pathSeparator).map(::File)

    assertEquals(
      listOf(
        "DrawsInACapturedVariable > drawingCapture (ComposeWindow at ConstructionTests.kt:78)",
        "DrawsInAnEagerField > plainBody (ComposeWindow at ConstructionTests.kt:24)",
        "DrawsInAnInitBlock > plainBody (ComposeWindow at ConstructionTests.kt:32)",
        "DrawsInOneConstructor > drawingConstructor (ComposeWindow at ConstructionTests.kt:91)",
        "DrawsInSetUp > plainBody (ComposeWindow at DrawingHelpers.kt:12)",
        "DrawsThroughClasses > aCompanionField (ComposeWindow at ConstructionTests.kt:15)",
        "DrawsThroughClasses > aField (ComposeWindow at ConstructionTests.kt:10)",
        "DrawsThroughClasses > aLibraryCallback (ComposeWindow at ConstructionTests.kt:20)",
        "DrawsThroughHelpers > aFunction (ComposeWindow at DrawingHelpers.kt:12)",
        "DrawsThroughHelpers > aFunctionInsideALambda (ComposeWindow at DrawingHelpers.kt:12)",
        "DrawsThroughHelpers > anInterface (runComposeUiTest at DrawingHelpers.kt:20)",
        "DrawsWhenAFieldIsUsed > aLazyField (ComposeWindow at ConstructionTests.kt:56)",
        "DrawsWhenAFieldIsUsed > aStoredLambda (ComposeWindow at ConstructionTests.kt:53)",
        "DrawsWhenAFieldIsUsed > aStoredObject (ComposeWindow at ConstructionTests.kt:20)",
        "DrawsWhenAFieldIsUsed > aStoredReference (runComposeUiTest at DrawingHelpers.kt:20)",
        "MarkedByFunction > unmarkedDraws (runComposeUiTest at DrawingTests.kt:31)",
        "MarkedByFunction > unmarkedReadsAScene (ImageComposeScene at DrawingTests.kt:24)",
        "UnmarkedHeir > draws (ComposeWindow at DrawingHelpers.kt:12)",
      ),
      drawingTestsInFastTier(classpath, setOf("heavy")).map { it.removePrefix("dev.marzahn.gloriana.fixtures.") },
    )
  }
}
