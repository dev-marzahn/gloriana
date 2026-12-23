package dev.marzahn.gloriana.logic.testing

import org.junit.jupiter.api.Tag

const val HEAVY_TAG = "heavy"
const val JCEF_LIVE_TAG = "jcef-live"
const val DESKTOP_WINDOW_TAG = "desktop-window"
const val HEAVY_E2E_TAG = "e2e"
const val HEAVY_UI_TAG = "ui"
const val HEAVY_SCREENSHOT_TAG = "screenshot"
const val HEAVY_SLOW_TAG = "slow"

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(HEAVY_TAG)
@Tag(HEAVY_E2E_TAG)
annotation class HeavyE2e

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(HEAVY_TAG)
@Tag(HEAVY_UI_TAG)
annotation class HeavyUi

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(HEAVY_TAG)
@Tag(HEAVY_SCREENSHOT_TAG)
annotation class HeavyScreenshot

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(HEAVY_TAG)
@Tag(HEAVY_SLOW_TAG)
annotation class HeavySlow
