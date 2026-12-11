package com.tungsten.fcl.voice

/** RNNoise v0.1, two 10 ms frames of mono 48 kHz PCM16 per call. Thread confined. */
internal class NeuralNoise : AutoCloseable {
    private var handle = createNative()
    init { check(handle != 0L) }
    fun process(frame: ShortArray): Float {
        check(handle != 0L && frame.size == 960)
        return processNative(handle, frame)
    }
    override fun close() { if (handle != 0L) { destroyNative(handle); handle = 0 } }
    private external fun createNative(): Long
    private external fun processNative(handle: Long, frame: ShortArray): Float
    private external fun destroyNative(handle: Long)
    companion object {
        private val loaded = runCatching { System.loadLibrary("astra_rnnoise") }.isSuccess
        fun open(): NeuralNoise? = if (loaded) runCatching { NeuralNoise() }.getOrNull() else null
    }
}

/** One encoder/decoder per stream; 20 ms 48 kHz PCM16. Never share across threads. */
internal class OpusVoice(private val encoder: Boolean) : AutoCloseable {
    private var handle = if (encoder) createEncoder() else createDecoder()
    init { check(handle != 0L) }
    fun encode(input: ShortArray, output: ByteArray): Int {
        check(encoder && handle != 0L)
        return encodeNative(handle, input, output)
    }
    fun decode(input: ByteArray?, size: Int, output: ShortArray): Int {
        check(!encoder && handle != 0L)
        return decodeNative(handle, input, size, output)
    }
    override fun close() { if (handle != 0L) { destroyNative(handle, encoder); handle = 0 } }
    private external fun createEncoder(): Long
    private external fun createDecoder(): Long
    private external fun encodeNative(handle: Long, input: ShortArray, output: ByteArray): Int
    private external fun decodeNative(handle: Long, input: ByteArray?, size: Int, output: ShortArray): Int
    private external fun destroyNative(handle: Long, encoder: Boolean)
    companion object {
        private val loaded = runCatching { System.loadLibrary("astra_opus") }.isSuccess
        fun open(encoder: Boolean): OpusVoice? = if (loaded) runCatching { OpusVoice(encoder) }.getOrNull() else null
    }
}
