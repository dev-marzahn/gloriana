package dev.marzahn.gloriana.logic.bulkimport

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.fallingBackTo
import dev.marzahn.gloriana.logic.assets.CacheDirectory
import dev.marzahn.gloriana.logic.assets.LibraryDirectory
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryAnswer
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryChoice
import dev.marzahn.gloriana.logic.characters.AlreadyInLibraryQuestion
import dev.marzahn.gloriana.logic.characters.AvatarTranscoder
import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.characters.ImportHold
import dev.marzahn.gloriana.logic.characters.TranscodedAvatar
import dev.marzahn.gloriana.logic.characters.powerOfTwoDownsampling
import dev.marzahn.gloriana.logic.connection.api.LocalNetworkAccess
import dev.marzahn.gloriana.logic.connection.api.OpenLocalNetwork
import dev.marzahn.gloriana.logic.contextlog.ContextLogDatabase
import dev.marzahn.gloriana.logic.contextlog.desktopContextLogDatabase
import dev.marzahn.gloriana.logic.debug.DebuggableBuild
import dev.marzahn.gloriana.logic.debug.Faults
import dev.marzahn.gloriana.logic.di.logicModule
import dev.marzahn.gloriana.logic.importing.ImportOutcome
import dev.marzahn.gloriana.logic.keys.DeviceKey
import dev.marzahn.gloriana.logic.keys.DeviceKeyStore
import dev.marzahn.gloriana.logic.keys.NewDeviceKey
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.desktopGlorianaDatabase
import dev.marzahn.gloriana.logic.tasks.BackgroundNotice
import dev.marzahn.gloriana.logic.tasks.KeepAlive
import dev.marzahn.gloriana.logic.tasks.KeepAliveLosses
import dev.marzahn.gloriana.logic.tasks.TaskHold
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Measurement
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.benchmark.Warmup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import javax.imageio.ImageIO

private const val EXPECTED_CARDS = 500
private const val DESKTOP_BUDGET_MS = 30_000L
private const val TIMING_RUNS = 5
private const val MIN_CORPUS_BYTES = 250_000_000L
private const val NANOS_PER_MILLI = 1_000_000L
private const val ZIP_PROPERTY = "gloriana.bulk500Zip"

@State(Scope.Benchmark)
@BenchmarkMode(Mode.SingleShotTime)
@OutputTimeUnit(BenchmarkTimeUnit.MILLISECONDS)
@Warmup(iterations = 0)
@Measurement(iterations = TIMING_RUNS)
class BulkImport500Benchmark {
  private lateinit var zipPath: Path
  private lateinit var tempDir: Path

  @Setup
  fun setUp() {
    val configured = System.getProperty(ZIP_PROPERTY)
      ?: Paths.get("build", "generated", "importSearchFixtures", "bulk-500", "bulk-500-characters.zip").toString()
    zipPath = Paths.get(configured).toAbsolutePath().normalize()
    check(Files.isRegularFile(zipPath)) { "Missing bulk-500 corpus zip at $zipPath" }
    check(Files.size(zipPath) >= MIN_CORPUS_BYTES) {
      "Expected ~300 MB PNG corpus zip at $zipPath, found ${Files.size(zipPath)} bytes"
    }
    tempDir = Files.createTempDirectory("gloriana-bulk-500-bench-")
  }

  @TearDown
  fun tearDown() {
    tempDir.toFile().deleteRecursively()
  }

  @Benchmark
  fun import500PngCharacterCards(): Int = runBlocking {
    val runDir = Files.createTempDirectory(tempDir, "run-")
    val scope = ApplicationScope(Dispatchers.Default) {}
    val koin = koinApplication {
      modules(
        logicModule,
        module {
          single { scope }
          single<KeepAlive> { NoOpKeepAlive }
          single<DeviceKeyStore> { NoOpDeviceKeyStore }
          single { ProblemLog { _, _ -> } }
          single<ImportHold> { ImportHold.None }
          single<DebuggableBuild> { DebuggableBuild { false } }
          single<Faults> { Faults.None }
          single<LibraryDirectory> { LibraryDirectory { runDir } }
          single<CacheDirectory> { CacheDirectory { runDir.resolve("cache") } }
          single<AvatarTranscoder> { imageIoAvatarTranscoder() }
          single<LocalNetworkAccess> { OpenLocalNetwork }
          single { desktopGlorianaDatabase(runDir) }
          single { desktopContextLogDatabase(runDir) }
        },
      )
    }
    try {
      val importer = koin.koin.get<BulkImporter>()
      val outcome = importer.import(
        BulkImportSource.Zip(DesktopPickedFile(zipPath)),
        AlreadyInLibraryQuestion { AlreadyInLibraryAnswer(AlreadyInLibraryChoice.Copy, forTheRestOfThePick = true) },
      )
      val completed = outcome as? ImportOutcome.Completed<BulkImportReport>
        ?: error("Bulk import failed: $outcome")
      check(completed.report.failed.isEmpty()) { "Unexpected failures: ${completed.report.failed}" }
      check(completed.report.imported.size == EXPECTED_CARDS) {
        "Expected $EXPECTED_CARDS imported, got ${completed.report.imported.size}"
      }
      completed.report.imported.size
    } finally {
      fallingBackTo(Unit) { koin.koin.get<GlorianaDatabase>().close() }
      fallingBackTo(Unit) { koin.koin.get<ContextLogDatabase>().close() }
      koin.close()
      scope.cancel()
      runDir.toFile().deleteRecursively()
    }
  }
}

private fun imageIoAvatarTranscoder(): AvatarTranscoder = AvatarTranscoder { image, maxPixels ->
  image().use { input ->
    ImageIO.createImageInputStream(input)?.use { stream ->
      val reader = ImageIO.getImageReaders(stream).asSequence().firstOrNull() ?: return@use null
      try {
        reader.input = stream
        val factor = powerOfTwoDownsampling(reader.getWidth(0), reader.getHeight(0), maxPixels)
        val param = reader.defaultReadParam.apply { setSourceSubsampling(factor, factor, 0, 0) }
        val decoded = reader.read(0, param)
        val png = ByteArrayOutputStream().also { ImageIO.write(decoded, "png", it) }.toByteArray()
        TranscodedAvatar(png, downsampled = factor > 1)
      } finally {
        reader.dispose()
      }
    }
  }
}

private object NoOpKeepAlive : KeepAlive {
  override suspend fun start(shown: Flow<BackgroundNotice?>, losses: KeepAliveLosses) = Unit

  override fun stop() = Unit

  override fun holdWhileRunning(): TaskHold = TaskHold {}
}

private object NoOpDeviceKeyStore : DeviceKeyStore {
  override fun find(name: String): DeviceKey = DeviceKey.NoStore

  override fun create(): NewDeviceKey = NewDeviceKey.NoStore

  override fun delete(name: String) = Unit
}

fun main(args: Array<String>) {
  val zipArg = args.firstOrNull()
    ?: System.getProperty(ZIP_PROPERTY)
    ?: "sharedLogic/build/generated/importSearchFixtures/bulk-500/bulk-500-characters.zip"
  System.setProperty(ZIP_PROPERTY, zipArg)
  val benchmark = BulkImport500Benchmark()
  benchmark.setUp()
  val timingsMs = mutableListOf<Long>()
  try {
    repeat(TIMING_RUNS) {
      val startNanos = System.nanoTime()
      benchmark.import500PngCharacterCards()
      timingsMs += (System.nanoTime() - startNanos) / NANOS_PER_MILLI
    }
  } finally {
    benchmark.tearDown()
  }
  val medianMs = timingsMs.sorted()[timingsMs.size / 2]
  check(medianMs < DESKTOP_BUDGET_MS) {
    "Desktop bulk 500 median ${medianMs}ms exceeded ${DESKTOP_BUDGET_MS}ms (runs=$timingsMs)"
  }
  println("BULK_500_DESKTOP_TIMINGS_MS=$timingsMs medianMs=$medianMs")
}
