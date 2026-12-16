package com.zxhhyj.music.app.startup

import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory

/**
 * 平台额外提供的媒体源工厂。
 *
 * Navidrome 只在原生客户端提供：浏览器端连第三方音乐服务器要跨域，而 Navidrome 默认不发
 * CORS 头，Web 版只保留云端曲库。这里用 expect/actual 而不是运行时判断，
 * 保证 provider 代码根本不会进 wasm 产物。
 * Navidrome is native-only: browser clients would need CORS headers that Navidrome does not send by
 * default, so the web build keeps only the cloud library. expect/actual (instead of a
 * runtime check) keeps the provider out of the wasm artifact entirely.
 */
internal expect fun navidromeMediaSourceFactory(): MediaSourceProviderFactory?
