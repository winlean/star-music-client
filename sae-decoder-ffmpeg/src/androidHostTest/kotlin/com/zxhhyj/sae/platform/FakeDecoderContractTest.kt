package com.zxhhyj.sae.platform

import com.zxhhyj.sae.platform.audio.Pcm16Decoder
import com.zxhhyj.sae.platform.audio.Pcm16DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 解码器契约：格式/读取单位/seek/关闭生命周期，可注入 fake factory。 */
class FakeDecoderContractTest {

    private class FakeDecoder : Pcm16Decoder {
        override val format = PcmFormat(sampleRate = 44_100, channels = 2)
        override val durationMs = 5_000L
        var closed = false
            private set
        private var positionMs = 0L
        private val samples = ShortArray(4) { (it + 1).toShort() }

        override fun read(target: ShortArray, maxShorts: Int): Int {
            val count = minOf(maxShorts, samples.size)
            samples.copyInto(target, 0, 0, count)
            return count
        }

        override fun seek(positionMs: Long): Boolean {
            this.positionMs = positionMs
            return true
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeFactory(val decoder: FakeDecoder?) : Pcm16DecoderFactory {
        override val available: Boolean get() = decoder != null
        override val unavailableReason: String? get() = if (decoder == null) "fake decoder missing" else null
        override fun open(localPath: String): Pcm16Decoder? = decoder
    }

    @Test
    fun fakeDecoderExposesFormatReadCountSeekAndClose() {
        val decoder = FakeDecoder()
        val factory = FakeFactory(decoder)
        val opened = factory.open("/tmp/any.flac")
        assertSame(decoder, opened)
        assertEquals(44_100, opened!!.format.sampleRate)
        assertEquals(2, opened.format.channels)
        assertEquals(5_000L, opened.durationMs)

        val target = ShortArray(16)
        assertEquals(4, opened.read(target, 8))
        assertEquals(listOf<Short>(1, 2, 3, 4), target.take(4))
        assertTrue(opened.seek(1_000))
        opened.close()
        assertTrue(decoder.closed)
    }

    @Test
    fun unavailableFactoryReportsReasonAndOpensNothing() {
        val factory = FakeFactory(null)
        assertEquals(false, factory.available)
        assertEquals("fake decoder missing", factory.unavailableReason)
        assertNull(factory.open("/tmp/any.flac"))
    }
}
