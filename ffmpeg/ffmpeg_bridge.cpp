#include <jni.h>

#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>

extern "C" {
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
}

namespace {

struct Decoder {
    AVFormatContext *format = nullptr;
    AVCodecContext *codec = nullptr;
    SwrContext *resampler = nullptr;
    AVPacket *packet = nullptr;
    AVFrame *frame = nullptr;
    int stream = -1;
    int outRate = 44100;
    int outChannels = 2;
    int64_t durationMs = 0;
    std::vector<int16_t> pcm;
    size_t pcmOffset = 0;
    bool eof = false;
};

void closeDecoder(Decoder *decoder) {
    if (!decoder) return;
    if (decoder->resampler) swr_free(&decoder->resampler);
    if (decoder->frame) av_frame_free(&decoder->frame);
    if (decoder->packet) av_packet_free(&decoder->packet);
    if (decoder->codec) avcodec_free_context(&decoder->codec);
    if (decoder->format) avformat_close_input(&decoder->format);
    delete decoder;
}

bool decodeFrame(Decoder *decoder) {
    while (!decoder->eof) {
        const int read = av_read_frame(decoder->format, decoder->packet);
        if (read < 0) {
            decoder->eof = true;
            avcodec_send_packet(decoder->codec, nullptr);
        } else if (decoder->packet->stream_index != decoder->stream) {
            av_packet_unref(decoder->packet);
            continue;
        } else {
            const int sent = avcodec_send_packet(decoder->codec, decoder->packet);
            av_packet_unref(decoder->packet);
            if (sent < 0) return false;
        }

        const int received = avcodec_receive_frame(decoder->codec, decoder->frame);
        if (received == AVERROR(EAGAIN)) continue;
        if (received == AVERROR_EOF || received < 0) return false;
        return true;
    }
    return false;
}

bool resampleFrame(Decoder *decoder) {
    const int maxOut = static_cast<int>(av_rescale_rnd(
        swr_get_delay(decoder->resampler, decoder->codec->sample_rate) + decoder->frame->nb_samples,
        decoder->outRate,
        decoder->codec->sample_rate,
        AV_ROUND_UP));
    std::vector<int16_t> converted(static_cast<size_t>(maxOut) * decoder->outChannels);
    uint8_t *output[1] = {reinterpret_cast<uint8_t *>(converted.data())};
    const int samples = swr_convert(
        decoder->resampler,
        output,
        maxOut,
        const_cast<const uint8_t **>(decoder->frame->extended_data),
        decoder->frame->nb_samples);
    if (samples <= 0) return false;
    converted.resize(static_cast<size_t>(samples) * decoder->outChannels);
    decoder->pcm.insert(decoder->pcm.end(), converted.begin(), converted.end());
    return true;
}

bool fillPcm(Decoder *decoder) {
    while (decoder->pcmOffset >= decoder->pcm.size()) {
        decoder->pcm.clear();
        decoder->pcmOffset = 0;
        if (!decodeFrame(decoder)) return false;
        if (!resampleFrame(decoder)) {
            av_frame_unref(decoder->frame);
            continue;
        }
        av_frame_unref(decoder->frame);
    }
    return true;
}

Decoder *openDecoder(const char *path) {
    auto *decoder = new Decoder();
    if (avformat_open_input(&decoder->format, path, nullptr, nullptr) < 0) {
        closeDecoder(decoder);
        return nullptr;
    }
    if (avformat_find_stream_info(decoder->format, nullptr) < 0) {
        closeDecoder(decoder);
        return nullptr;
    }
    decoder->stream = av_find_best_stream(decoder->format, AVMEDIA_TYPE_AUDIO, -1, -1, nullptr, 0);
    if (decoder->stream < 0) {
        closeDecoder(decoder);
        return nullptr;
    }
    const AVCodec *codec = avcodec_find_decoder(
        decoder->format->streams[decoder->stream]->codecpar->codec_id);
    if (!codec) {
        closeDecoder(decoder);
        return nullptr;
    }
    decoder->codec = avcodec_alloc_context3(codec);
    if (!decoder->codec ||
        avcodec_parameters_to_context(
            decoder->codec, decoder->format->streams[decoder->stream]->codecpar) < 0 ||
        avcodec_open2(decoder->codec, codec, nullptr) < 0) {
        closeDecoder(decoder);
        return nullptr;
    }

    AVChannelLayout outLayout;
    av_channel_layout_default(&outLayout, decoder->outChannels);
    if (swr_alloc_set_opts2(
            &decoder->resampler,
            &outLayout,
            AV_SAMPLE_FMT_S16,
            decoder->outRate,
            &decoder->codec->ch_layout,
            decoder->codec->sample_fmt,
            decoder->codec->sample_rate,
            0,
            nullptr) < 0 ||
        swr_init(decoder->resampler) < 0) {
        av_channel_layout_uninit(&outLayout);
        closeDecoder(decoder);
        return nullptr;
    }
    av_channel_layout_uninit(&outLayout);

    decoder->packet = av_packet_alloc();
    decoder->frame = av_frame_alloc();
    if (!decoder->packet || !decoder->frame) {
        closeDecoder(decoder);
        return nullptr;
    }
    decoder->durationMs = decoder->format->duration > 0
        ? decoder->format->duration * 1000 / AV_TIME_BASE
        : 0;
    return decoder;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeOpen(JNIEnv *env, jclass, jstring path) {
    if (!path) return 0;
    const char *utf8 = env->GetStringUTFChars(path, nullptr);
    if (!utf8) return 0;
    Decoder *decoder = openDecoder(utf8);
    env->ReleaseStringUTFChars(path, utf8);
    return reinterpret_cast<jlong>(decoder);
}

JNIEXPORT jlong JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeDurationMs(JNIEnv *, jclass, jlong handle) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    return decoder ? decoder->durationMs : 0;
}

JNIEXPORT jint JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeSampleRate(JNIEnv *, jclass, jlong handle) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    return decoder ? decoder->outRate : 0;
}

JNIEXPORT jint JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeChannels(JNIEnv *, jclass, jlong handle) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    return decoder ? decoder->outChannels : 0;
}

JNIEXPORT jint JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeRead(
    JNIEnv *env, jclass, jlong handle, jshortArray target, jint maxShorts) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    if (!decoder || !target || maxShorts <= 0) return -1;
    if (!fillPcm(decoder)) return 0;
    const size_t available = decoder->pcm.size() - decoder->pcmOffset;
    const size_t count = std::min<size_t>(available, static_cast<size_t>(maxShorts));
    env->SetShortArrayRegion(
        target, 0, static_cast<jsize>(count),
        reinterpret_cast<const jshort *>(decoder->pcm.data() + decoder->pcmOffset));
    decoder->pcmOffset += count;
    return static_cast<jint>(count);
}

JNIEXPORT jboolean JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeSeek(JNIEnv *, jclass, jlong handle, jlong ms) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    if (!decoder) return JNI_FALSE;
    const int64_t target = ms * AV_TIME_BASE / 1000;
    if (av_seek_frame(decoder->format, -1, target, AVSEEK_FLAG_BACKWARD) < 0) return JNI_FALSE;
    avcodec_flush_buffers(decoder->codec);
    decoder->pcm.clear();
    decoder->pcmOffset = 0;
    decoder->eof = false;
    swr_init(decoder->resampler);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_zxhhyj_music_platform_FfmpegDecoder_nativeClose(JNIEnv *, jclass, jlong handle) {
    closeDecoder(reinterpret_cast<Decoder *>(handle));
}

}
