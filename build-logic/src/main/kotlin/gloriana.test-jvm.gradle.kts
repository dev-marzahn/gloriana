private val testMaxHeapSize = catalog.version("test-max-heap")
private val testForks = buildSlotCpus().map(BuildSlot::halfTheSlot)

tasks.withType<Test>().configureEach {
  maxHeapSize = testMaxHeapSize
  maxParallelForks = testForks.get()
}
