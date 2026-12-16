/*
 * Minimal ABI declarations for HarmonyOS Network Kit native HTTP client.
 * Only the subset used by Star Music's authenticated media downloader.
 */
#ifndef STAR_MUSIC_NET_HTTP_MIN_H
#define STAR_MUSIC_NET_HTTP_MIN_H

#include <stdint.h>
#include <stddef.h>

typedef struct Http_Headers Http_Headers;
typedef struct Http_Request Http_Request;
typedef struct Http_Response Http_Response;

typedef struct Http_Buffer {
    const char *buffer;
    uint32_t length;
} Http_Buffer;

typedef struct Http_RequestOptions {
    const char *method;
    uint32_t priority;
    Http_Headers *headers;
    uint32_t readTimeout;
    uint32_t connectTimeout;
    int32_t httpProtocol;
    void *httpProxy;
    const char *caPath;
    int64_t resumeFrom;
    int64_t resumeTo;
    void *clientCert;
    const char *dnsOverHttps;
    int32_t addressFamily;
} Http_RequestOptions;

typedef struct Http_Response {
    Http_Buffer body;
    int32_t responseCode;
    Http_Headers *headers;
    char *cookies;
    void *performanceTiming;
    void (*destroyResponse)(Http_Response **response);
} Http_Response;

typedef struct Http_Request {
    uint32_t requestId;
    char *url;
    Http_RequestOptions *options;
} Http_Request;

typedef void (*Http_ResponseCallback)(Http_Response *response, uint32_t errCode);
typedef void (*Http_OnDataReceiveCallback)(const char *data, size_t length);
typedef void (*Http_OnProgressCallback)(uint64_t totalSize, uint64_t transferredSize);
typedef void (*Http_OnHeaderReceiveCallback)(Http_Headers *headers);
typedef void (*Http_OnVoidCallback)(void);

typedef struct Http_EventsHandler {
    Http_OnDataReceiveCallback onDataReceive;
    Http_OnProgressCallback onUploadProgress;
    Http_OnProgressCallback onDownloadProgress;
    Http_OnHeaderReceiveCallback onHeadersReceive;
    Http_OnVoidCallback onDataEnd;
    Http_OnVoidCallback onCanceled;
} Http_EventsHandler;

Http_Headers *OH_Http_CreateHeaders(void);
void OH_Http_DestroyHeaders(Http_Headers **headers);
uint32_t OH_Http_SetHeaderValue(Http_Headers *headers, const char *name, const char *value);
Http_Request *OH_Http_CreateRequest(const char *url);
int OH_Http_Request(Http_Request *request, Http_ResponseCallback callback, Http_EventsHandler handler);
void OH_Http_Destroy(Http_Request **request);

#endif
