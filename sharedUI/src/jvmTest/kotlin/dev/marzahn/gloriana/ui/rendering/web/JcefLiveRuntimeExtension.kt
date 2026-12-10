package dev.marzahn.gloriana.ui.rendering.web

import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

private const val JCEF_LOCK_FILE_PROPERTY = "gloriana.jcef.lockFile"
private const val SESSION_KEY = "jcef-live-runtime-session"

class JcefLiveRuntimeExtension : BeforeAllCallback {
  override fun beforeAll(context: ExtensionContext) {
    context.root.getStore(NAMESPACE).getOrComputeIfAbsent(
      SESSION_KEY,
      { JcefLiveRuntimeSession.start() },
      JcefLiveRuntimeSession::class.java,
    )
  }

  private companion object {
    val NAMESPACE: ExtensionContext.Namespace = ExtensionContext.Namespace.create(JcefLiveRuntimeExtension::class.java)
  }
}

private class JcefLiveRuntimeSession(
  private val lock: JcefProcessLock,
) : AutoCloseable {
  override fun close() {
    try {
      DesktopJcefApp.disposeIfInitialized()
    } finally {
      lock.close()
    }
  }

  companion object {
    fun start(): JcefLiveRuntimeSession {
      val lockPath = System.getProperty(JCEF_LOCK_FILE_PROPERTY)
      require(!lockPath.isNullOrBlank()) { "$JCEF_LOCK_FILE_PROPERTY must be set for jcef-live runs" }
      val lock = JcefProcessLock.acquire(Path.of(lockPath))
      try {
        DesktopJcefApp.acquire(DesktopSandboxPolicy.resolveForInProcessApp())
      } catch (failure: Throwable) {
        lock.close()
        throw failure
      }
      return JcefLiveRuntimeSession(lock)
    }
  }
}

private class JcefProcessLock(
  private val channel: FileChannel,
  private val lock: FileLock,
) : AutoCloseable {
  override fun close() {
    try {
      lock.release()
    } finally {
      channel.close()
    }
  }

  companion object {
    fun acquire(path: Path): JcefProcessLock {
      path.parent?.let(Files::createDirectories)
      val channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
      val lock = try {
        channel.lock()
      } catch (failure: Throwable) {
        channel.close()
        throw failure
      }
      return JcefProcessLock(channel, lock)
    }
  }
}
