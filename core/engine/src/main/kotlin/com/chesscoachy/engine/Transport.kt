package com.chesscoachy.engine

import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Line-based UCI transport so the engine client can run against JNI or a host process (tests). */
interface EngineTransport {
    fun send(cmd: String)
    /** Next output line, or null after [timeoutMs] with nothing available. */
    fun readLine(timeoutMs: Int): String?
}

/** In-process Stockfish compiled with the NDK (see uci_bridge.cpp). */
internal object NativeStockfish : EngineTransport {
    init { System.loadLibrary("stockfish") }

    external fun nativeStart(dir: String)
    external fun nativeSend(cmd: String)
    external fun nativeReadLine(timeoutMs: Int): String?

    override fun send(cmd: String) = nativeSend(cmd)
    override fun readLine(timeoutMs: Int): String? = nativeReadLine(timeoutMs)
}

/** Runs an external UCI binary, used by JVM unit tests and content tooling. */
class ProcessTransport(binary: File) : EngineTransport {
    private val process = ProcessBuilder(binary.absolutePath).directory(binary.parentFile).redirectErrorStream(true).start()
    private val writer = process.outputStream.bufferedWriter()
    private val queue = LinkedBlockingQueue<String>()

    init {
        Thread {
            BufferedReader(InputStreamReader(process.inputStream)).useLines { lines -> lines.forEach { queue.put(it) } }
        }.apply { isDaemon = true }.start()
    }

    override fun send(cmd: String) { writer.write(cmd); writer.newLine(); writer.flush() }
    override fun readLine(timeoutMs: Int): String? = queue.poll(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
    fun destroy() = process.destroy()
}
