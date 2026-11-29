package dev.marzahn.gloriana.ui.images

import android.content.Context
import coil3.PlatformContext
import org.koin.core.scope.Scope

internal actual fun Scope.platformContext(): PlatformContext = get<Context>()
