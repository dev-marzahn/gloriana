package dev.marzahn.gloriana.ui

import java.io.File
import java.net.JarURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BundledLicencesTest {
  private val commonLicencesDir: Path = Path.of("src/commonMain/composeResources/files/licenses")
  private val jvmLicencesDir: Path = Path.of("src/jvmMain/composeResources/files/licenses")

  @Test
  fun commonMainAndJvmMainLicencesAreDisjointAndPackagedWithoutBlanks() {
    val commonFiles = listRegularFileNames(commonLicencesDir)
    val jvmFiles = listRegularFileNames(jvmLicencesDir)

    assertEquals(emptySet(), commonFiles.intersect(jvmFiles), "Licence files must live in either commonMain or jvmMain")
    assertEquals(SHARED_LICENCES, commonFiles, "commonMain must hold only shared Android + desktop licences")
    assertEquals(DESKTOP_ONLY_LICENCES, jvmFiles, "jvmMain must hold only desktop-only licences")

    val bundledFiles = discoverBundledLicenceFiles()
    assertEquals(commonFiles + jvmFiles, bundledFiles, "JVM package must carry all commonMain and jvmMain licences")

    val emptyFiles = bundledFiles.filter { fileName ->
      readBundledLicence(fileName).isNullOrBlank()
    }
    assertEquals(emptyList(), emptyFiles, "Bundled licence files must not be blank")
  }

  @Test
  fun everyShippedCatalogLibraryMapsToBundledLicenceTexts() {
    val catalogAliases = assertNotNull(
      readCatalogLibraryAliases(),
      "Missing $CATALOG_LIBRARIES_PROPERTY system property; run through Gradle :sharedUI:jvmTest",
    )
    assertTrue(catalogAliases.isNotEmpty(), "$CATALOG_LIBRARIES_PROPERTY must list the catalog library aliases")
    val knownAliases = SHIPPED_LIBRARY_LICENCES.keys + CATALOG_LIBRARIES_NOT_SHIPPED

    val unmapped = (catalogAliases - knownAliases).sorted()
    assertEquals(
      emptyList(),
      unmapped,
      "Unmapped libraries in the version catalogs; bundle their licence text and map them here",
    )

    val stale = (knownAliases - catalogAliases).sorted()
    assertEquals(emptyList(), stale, "Stale library aliases in BundledLicencesTest")

    val commonFiles = listRegularFileNames(commonLicencesDir)
    val allJvmFiles = commonFiles + listRegularFileNames(jvmLicencesDir)
    val missing = SHIPPED_LIBRARY_LICENCES.flatMap { (alias, requirement) ->
      val available = when (requirement.target) {
        LicenceTarget.COMMON -> commonFiles
        LicenceTarget.DESKTOP_ONLY -> allJvmFiles
      }
      requirement.files
        .filter { it !in available }
        .map { "$alias -> $it (${requirement.target})" }
    }
    assertEquals(emptyList(), missing, "Missing bundled licence files for shipped libraries")
  }

  @Test
  fun ksoupMitLicenceCarriesBothUpstreamCopyrightLines() {
    val text = assertNotNull(
      readBundledLicence("ksoup-LICENSE.txt"),
      "ksoup-LICENSE.txt must be packaged as a Compose resource",
    )
    assertTrue("Jonathan Hedley" in text, "Ksoup licence must credit Jonathan Hedley")
    assertTrue("FLEEK SOFT" in text, "Ksoup licence must credit FLEEK SOFT")
    assertTrue("Permission is hereby granted, free of charge" in text, "Ksoup licence must contain MIT terms")
  }

  private fun listRegularFileNames(dir: Path): Set<String> =
    dir.listDirectoryEntries()
      .filter(Files::isRegularFile)
      .map(Path::name)
      .toSet()

  private fun readCatalogLibraryAliases(): Set<String>? =
    System.getProperty(CATALOG_LIBRARIES_PROPERTY)
      ?.split(',')
      ?.map(String::trim)
      ?.filter(String::isNotEmpty)
      ?.toSet()

  private fun discoverBundledLicenceFiles(): Set<String> =
    javaClass.classLoader
      .getResources(LICENCES_RESOURCE_PREFIX)
      .toList()
      .flatMap(::listResourceNames)
      .toSet()

  private fun listResourceNames(url: URL): List<String> =
    when (url.protocol) {
      "file" -> File(url.toURI())
        .listFiles()
        .orEmpty()
        .filter(File::isFile)
        .map(File::getName)
      "jar" -> (url.openConnection() as JarURLConnection).jarFile
        .entries()
        .asSequence()
        .filter { !it.isDirectory && it.name.startsWith(LICENCES_RESOURCE_PREFIX) }
        .map { it.name.removePrefix(LICENCES_RESOURCE_PREFIX) }
        .filter { it.isNotEmpty() && '/' !in it }
        .toList()
      else -> error("Unsupported resource URL protocol: ${url.protocol}")
    }

  private fun readBundledLicence(fileName: String): String? =
    javaClass.classLoader
      .getResourceAsStream("$LICENCES_RESOURCE_PREFIX$fileName")
      ?.bufferedReader()
      ?.use { it.readText() }

  private enum class LicenceTarget {
    COMMON,
    DESKTOP_ONLY,
  }

  private data class LicenceRequirement(
    val target: LicenceTarget,
    val files: Set<String>,
  )

  private companion object {
    const val CATALOG_LIBRARIES_PROPERTY = "gloriana.catalogLibraries"
    const val LICENCES_RESOURCE_PREFIX = "composeResources/dev.marzahn.gloriana.ui.resources/files/licenses/"
    const val APACHE_2 = "Apache-2.0.txt"

    val SHARED_LICENCES = setOf(
      APACHE_2,
      "BouncyCastle-LICENSE.txt",
      "Inter-LICENSE.txt",
      "JetBrainsMono-OFL.txt",
      "Literata-OFL.txt",
      "MaterialSymbols-LICENSE.txt",
      "PublicSuffixList-MPL-2.0.txt",
      "QuickJS-LICENSE.txt",
      "c-vector-LICENSE.txt",
      "jtokkit-LICENSE.txt",
      "ksoup-LICENSE.txt",
      "protobuf-LICENSE.txt",
      "slf4j-LICENSE.txt",
    )

    val DESKTOP_ONLY_LICENCES = setOf(
      "AppImage-type2-runtime-LICENSE.txt",
      "CEF-LICENSE.txt",
      "Chromium-LICENSE.txt",
      "JCEF-LICENSE.txt",
      "Skia-LICENSE.txt",
      "dbus-java-LICENSE.txt",
      "java-keyring-LICENSE.txt",
      "jkeychain-LICENSE.txt",
      "libffi-LICENSE.txt",
      "libfuse-LGPL-2.1.txt",
      "musl-LICENSE.txt",
      "secret-service-LICENSE.txt",
      "squashfuse-LICENSE.txt",
      "winpthreads-LICENSE.txt",
      "zlib-LICENSE.txt",
      "zstd-LICENSE.txt",
    )

    fun common(vararg files: String) = LicenceRequirement(LicenceTarget.COMMON, files.toSet())

    fun desktopOnly(vararg files: String) = LicenceRequirement(LicenceTarget.DESKTOP_ONLY, files.toSet())

    val SHIPPED_LIBRARY_LICENCES = mapOf(
      "kotlinx-coroutines-core" to common(APACHE_2),
      "kotlinx-coroutines-swing" to desktopOnly(APACHE_2),
      "kotlinx-serialization-core" to common(APACHE_2),
      "kotlinx-serialization-json" to common(APACHE_2),
      "coil-compose" to common(APACHE_2),
      "ktor-client-core" to common(APACHE_2),
      "ktor-client-okhttp" to common(APACHE_2, "PublicSuffixList-MPL-2.0.txt"),
      "ktor-client-content-negotiation" to common(APACHE_2),
      "ktor-serialization-kotlinx-json" to common(APACHE_2),
      "tink" to common(APACHE_2, "protobuf-LICENSE.txt"),
      "tink-android" to common(APACHE_2, "protobuf-LICENSE.txt"),
      "java-keyring" to desktopOnly(
        "java-keyring-LICENSE.txt",
        "dbus-java-LICENSE.txt",
        "jkeychain-LICENSE.txt",
        "secret-service-LICENSE.txt",
        "winpthreads-LICENSE.txt",
      ),
      "jna" to desktopOnly(APACHE_2, "libffi-LICENSE.txt"),
      "bouncycastle-prov" to common("BouncyCastle-LICENSE.txt"),
      "jtokkit" to common("jtokkit-LICENSE.txt"),
      "quickjs-kt" to common(APACHE_2, "QuickJS-LICENSE.txt", "c-vector-LICENSE.txt"),
      "compose-runtime" to common(APACHE_2),
      "compose-foundation" to common(APACHE_2),
      "compose-ui" to common(APACHE_2),
      "compose-components-resources" to common(APACHE_2),
      "compose-material3" to common(APACHE_2),
      "jetbrains-navigation3-ui" to common(APACHE_2),
      "jetbrains-lifecycle-viewmodel-compose" to common(APACHE_2),
      "jetbrains-lifecycle-runtime-compose" to common(APACHE_2),
      "jetbrains-lifecycle-viewmodel-savedstate" to common(APACHE_2),
      "jetbrains-lifecycle-viewmodel-navigation3" to common(APACHE_2),
      "jetbrains-markdown" to common(APACHE_2),
      "ksoup" to common("ksoup-LICENSE.txt"),
      "androidx-paging-common" to common(APACHE_2),
      "androidx-paging-compose" to common(APACHE_2),
      "androidx-room-runtime" to common(APACHE_2),
      "androidx-sqlite-bundled" to common(APACHE_2),
      "koin-core" to common(APACHE_2),
      "koin-android" to common(APACHE_2),
      "koin-compose" to common(APACHE_2),
      "koin-compose-viewmodel" to common(APACHE_2),
      "koin-compose-navigation3" to common(APACHE_2),
      "androidx-activity-compose" to common(APACHE_2),
      "androidx-webkit" to common(APACHE_2),
    )

    val CATALOG_LIBRARIES_NOT_SHIPPED = setOf(
      "kotlin-test",
      "kotlin-test-junit5",
      "junit-bom",
      "junit-platform-launcher",
      "kotlinx-benchmark-runtime",
      "kotlinx-coroutines-test",
      "ktor-server-core",
      "ktor-server-cio",
      "ktor-server-test-host",
      "compose-ui-test",
      "compose-ui-test-junit4",
      "androidx-paging-testing",
      "androidx-room-compiler",
      "androidx-room-testing",
      "koin-test",
      "androidx-test-espresso-core",
      "androidx-test-ext-junit",
      "androidx-test-runner",
      "androidx-test-orchestrator",
      "androidx-test-services",
      "androidx-test-uiautomator",
      "asm-tree",
      "konsist",
      "kotest-property",
      "proguard-gradle",
      "detekt-api",
      "detekt-test",
      "compose-rules-detekt",
    )
  }
}
