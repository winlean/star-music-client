#include "ffmpeg_bridge_ohos.h"

#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
#include <stdlib.h>

#define STAR_OUT_RATE 48000
#define STAR_OUT_CHANNELS 2

struct StarFfmpeg {
    AVFormatContext *format;
    AVCodecContext *codec;
    SwrContext *resampler;
    AVPacket *packet;
    AVFrame *frame;
    int stream;
    int eof;
    int64_t duration_ms;
};

static void star_close(StarFfmpeg *decoder) {
    if (!decoder) return;
    if (decoder->resampler) swr_free(&decoder->resampler);
    if (decoder->frame) av_frame_free(&decoder->frame);
    if (decoder->packet) av_packet_free(&decoder->packet);
    if (decoder->codec) avcodec_free_context(&decoder->codec);
    if (decoder->format) avformat_close_input(&decoder->format);
    free(decoder);
}

static int star_next_frame(StarFfmpeg *decoder) {
    for (;;) {
        int received = avcodec_receive_frame(decoder->codec, decoder->frame);
        if (received == 0) return 1;
        if (received != AVERROR(EAGAIN) && received != AVERROR_EOF) return -1;
        if (received == AVERROR_EOF) return 0;

        if (decoder->eof) return 0;
        int read = av_read_frame(decoder->format, decoder->packet);
        if (read < 0) {
            decoder->eof = 1;
            avcodec_send_packet(decoder->codec, NULL);
            continue;
        }
        if (decoder->packet->stream_index != decoder->stream) {
            av_packet_unref(decoder->packet);
            continue;
        }
        int sent = avcodec_send_packet(decoder->codec, decoder->packet);
        av_packet_unref(decoder->packet);
        if (sent < 0 && sent != AVERROR(EAGAIN)) return -1;
    }
}

StarFfmpeg *ffmpeg_bridge_open(const char *path) {
    if (!path) return NULL;
    StarFfmpeg *decoder = calloc(1, sizeof(StarFfmpeg));
    if (!decoder) return NULL;

    if (avformat_open_input(&decoder->format, path, NULL, NULL) < 0) {
        star_close(decoder);
        return NULL;
    }
    if (avformat_find_stream_info(decoder->format, NULL) < 0) {
        star_close(decoder);
        return NULL;
    }
    decoder->stream = av_find_best_stream(
        decoder->format, AVMEDIA_TYPE_AUDIO, -1, -1, NULL, 0);
    if (decoder->stream < 0) {
        star_close(decoder);
        return NULL;
    }

    AVCodecParameters *parameters = decoder->format->streams[decoder->stream]->codecpar;
    const AVCodec *codec = avcodec_find_decoder(parameters->codec_id);
    if (!codec) {
        star_close(decoder);
        return NULL;
    }
    decoder->codec = avcodec_alloc_context3(codec);
    if (!decoder->codec ||
        avcodec_parameters_to_context(decoder->codec, parameters) < 0 ||
        avcodec_open2(decoder->codec, codec, NULL) < 0) {
        star_close(decoder);
        return NULL;
    }

    AVChannelLayout out_layout;
    av_channel_layout_default(&out_layout, STAR_OUT_CHANNELS);
    int result = swr_alloc_set_opts2(
        &decoder->resampler,
        &out_layout,
        AV_SAMPLE_FMT_FLT,
        STAR_OUT_RATE,
        &decoder->codec->ch_layout,
        decoder->codec->sample_fmt,
        decoder->codec->sample_rate,
        0,
        NULL);
    av_channel_layout_uninit(&out_layout);
    if (result < 0 || swr_init(decoder->resampler) < 0) {
        star_close(decoder);
        return NULL;
    }

    decoder->packet = av_packet_alloc();
    decoder->frame = av_frame_alloc();
    if (!decoder->packet || !decoder->frame) {
        star_close(decoder);
        return NULL;
    }
    decoder->duration_ms = decoder->format->duration > 0
        ? decoder->format->duration * 1000 / AV_TIME_BASE
        : 0;
    return decoder;
}

int ffmpeg_bridge_sample_rate(StarFfmpeg *decoder) {
    return decoder ? STAR_OUT_RATE : 0;
}

int ffmpeg_bridge_channels(StarFfmpeg *decoder) {
    return decoder ? STAR_OUT_CHANNELS : 0;
}

int64_t ffmpeg_bridge_duration_ms(StarFfmpeg *decoder) {
    return decoder ? decoder->duration_ms : 0;
}

int ffmpeg_bridge_read(StarFfmpeg *decoder, float *out, int max_frames) {
    if (!decoder || !out || max_frames <= 0) return -1;

    for (;;) {
        uint8_t *target = (uint8_t *)out;
        int converted = swr_convert(decoder->resampler, &target, max_frames, NULL, 0);
        if (converted > 0) return converted;
        if (converted < 0) return -1;

        int next = star_next_frame(decoder);
        if (next < 0) return -1;
        if (next == 0) return 0;

        target = (uint8_t *)out;
        converted = swr_convert(
            decoder->resampler,
            &target,
            max_frames,
            (const uint8_t **)decoder->frame->extended_data,
            decoder->frame->nb_samples);
        av_frame_unref(decoder->frame);
        if (converted > 0) return converted;
        if (converted < 0) return -1;
    }
}

int ffmpeg_bridge_seek(StarFfmpeg *decoder, int64_t position_ms) {
    if (!decoder) return -1;
    int64_t target = position_ms * AV_TIME_BASE / 1000;
    if (av_seek_frame(decoder->format, -1, target, AVSEEK_FLAG_BACKWARD) < 0) return -1;
    avcodec_flush_buffers(decoder->codec);
    swr_close(decoder->resampler);
    if (swr_init(decoder->resampler) < 0) return -1;
    decoder->eof = 0;
    return 0;
}

void ffmpeg_bridge_close(StarFfmpeg *decoder) {
    star_close(decoder);
}
