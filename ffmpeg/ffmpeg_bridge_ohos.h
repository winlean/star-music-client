#ifndef STAR_FFMPEG_OHOS_H
#define STAR_FFMPEG_OHOS_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct StarFfmpeg StarFfmpeg;

StarFfmpeg *ffmpeg_bridge_open(const char *path);
int ffmpeg_bridge_sample_rate(StarFfmpeg *decoder);
int ffmpeg_bridge_channels(StarFfmpeg *decoder);
int64_t ffmpeg_bridge_duration_ms(StarFfmpeg *decoder);
int ffmpeg_bridge_read(StarFfmpeg *decoder, float *out, int max_frames);
int ffmpeg_bridge_seek(StarFfmpeg *decoder, int64_t position_ms);
void ffmpeg_bridge_close(StarFfmpeg *decoder);

#ifdef __cplusplus
}
#endif

#endif
