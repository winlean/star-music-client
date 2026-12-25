@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.unit.Dp
import kotlin.js.ExperimentalWasmJsInterop

/**
 * 浏览器端的 UI 平台钩子。
 *
 * 大部分是空实现：没有系统返回键、没有屏幕常亮开关、没有权限模型。
 * 本地媒体相关的能力在 wasm 端整体不提供（见 WasmUnsupported.kt）。
 */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
actual fun KeepScreenOn(enable: Boolean) = Unit

@Composable
actual fun PlatformEdgeToEdge(light: Boolean, navigationLight: Boolean) {
    LaunchedEffect(light) {
        jsSetThemeColor(if (light) "#F1F0F5" else "#070707")
    }
}

@JsFun("""(color) => {
  const metas = document.querySelectorAll('meta[name="theme-color"]');
  if (metas.length === 0) {
    const meta = document.createElement('meta');
    meta.name = 'theme-color';
    meta.content = color;
    document.head.appendChild(meta);
    return;
  }
  metas[0].removeAttribute('media');
  metas[0].content = color;
  for (let i = 1; i < metas.length; i++) metas[i].remove();
}""")
private external fun jsSetThemeColor(color: String)

@Composable
actual fun screenCornerRadius(): Dp = Dp(0f)

private object AlwaysGranted : PermissionState {
    override val granted: Boolean = true
    override fun request() = Unit
}

@Composable
actual fun rememberMediaPermissionState(): PermissionState = AlwaysGranted

@Composable
actual fun rememberNotificationPermissionState(): PermissionState = AlwaysGranted

@Composable
actual fun rememberAllFilesPermissionState(): PermissionState = AlwaysGranted

actual fun exitApplication() {
    // 浏览器不允许脚本关闭非脚本打开的窗口，这里只是尽力而为。
}

@Composable
actual fun PlatformNavigationInput(
    enabled: Boolean,
    backBlocked: Boolean,
    entryIds: List<Long>,
    currentEntryId: Long,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Boolean,
    onForward: () -> Unit,
    onHistoryEntry: (Long) -> Unit,
) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestBackBlocked by rememberUpdatedState(backBlocked)
    val latestCanGoBack by rememberUpdatedState(canGoBack)
    val latestCanGoForward by rememberUpdatedState(canGoForward)
    val latestOnBack by rememberUpdatedState(onBack)
    val latestOnForward by rememberUpdatedState(onForward)
    val latestOnHistoryEntry by rememberUpdatedState(onHistoryEntry)
    val encodedEntryIds = remember(entryIds) { entryIds.joinToString(",") }
    val currentIdStr = currentEntryId.toString()

    DisposableEffect(Unit) {
        jsAttachWebHistory(
            onBack = { latestOnBack() },
            onForward = { latestOnForward() },
            onHistoryEntry = { rawId -> rawId.toLongOrNull()?.let(latestOnHistoryEntry) },
        )
        onDispose {
            jsDetachWebHistory()
        }
    }

    SideEffect {
        jsSyncWebHistoryState(
            enabled = latestEnabled,
            backBlocked = latestBackBlocked,
            canGoBack = latestCanGoBack,
            canGoForward = latestCanGoForward,
            entryIdsCsv = encodedEntryIds,
            currentEntryId = currentIdStr,
        )
    }
}

@JsFun("""(onBack, onForward, onHistoryEntry) => {
  const prev = globalThis.__smWebHistory;
  if (prev && prev.listener) {
    window.removeEventListener('popstate', prev.listener);
    if (prev.restoreTimer) window.clearTimeout(prev.restoreTimer);
  }
  const state = {
    initialized: false,
    enabled: false,
    backBlocked: false,
    canGoBack: false,
    canGoForward: false,
    entryIds: [],
    currentEntryId: '',
    browserEntryId: '',
    browserPos: 0,
    ignoringPopCount: 0,
    pendingRestore: null,
    restoreTimer: 0,
    onBack,
    onForward,
    onHistoryEntry,
    listener: null,
  };
  const clearPendingRestore = () => {
    state.pendingRestore = null;
    if (state.restoreTimer) {
      window.clearTimeout(state.restoreTimer);
      state.restoreTimer = 0;
    }
  };
  const restoreBrowserTo = (entryId, pos, currentPos) => {
    const delta = pos - currentPos;
    if (delta === 0) return;
    state.browserEntryId = entryId;
    state.browserPos = pos;
    state.ignoringPopCount += 1;
    window.history.go(delta);
  };
  const scheduleRestoreIfUnchanged = (prevId, prevPos, targetPos) => {
    clearPendingRestore();
    state.pendingRestore = { prevId, prevPos, targetPos };
    state.restoreTimer = window.setTimeout(() => {
      const pending = state.pendingRestore;
      clearPendingRestore();
      if (!pending) return;
      if (state.currentEntryId === pending.prevId) {
        restoreBrowserTo(pending.prevId, pending.prevPos, pending.targetPos);
      }
    }, 50);
  };
  state.listener = (event) => {
    const s = event.state;
    if (state.ignoringPopCount > 0) {
      state.ignoringPopCount -= 1;
      if (s && s.__starNav) {
        state.browserEntryId = s.entryId;
        state.browserPos = s.pos;
      }
      return;
    }
    if (!s || !s.__starNav) return;
    const prevId = state.browserEntryId;
    const prevPos = state.browserPos;
    const targetId = s.entryId;
    const targetPos = s.pos;
    state.browserEntryId = targetId;
    state.browserPos = targetPos;
    if (!state.enabled) {
      restoreBrowserTo(prevId, prevPos, targetPos);
      return;
    }
    const isBack = targetPos < prevPos;
    const isForward = targetPos > prevPos;
    const prevIdx = state.entryIds.indexOf(prevId);
    const targetIdx = state.entryIds.indexOf(targetId);
    if (isBack) {
      if (state.backBlocked || !state.canGoBack) {
        restoreBrowserTo(prevId, prevPos, targetPos);
        return;
      }
      if (prevIdx >= 0 && targetIdx >= 0 && prevIdx - targetIdx > 1) {
        state.onHistoryEntry(targetId);
      } else {
        const handled = state.onBack();
        if (!handled) {
          restoreBrowserTo(prevId, prevPos, targetPos);
          return;
        }
      }
      scheduleRestoreIfUnchanged(prevId, prevPos, targetPos);
    } else if (isForward) {
      if (!state.canGoForward) {
        restoreBrowserTo(prevId, prevPos, targetPos);
        return;
      }
      if (prevIdx >= 0 && targetIdx >= 0 && targetIdx - prevIdx > 1) {
        state.onHistoryEntry(targetId);
      } else {
        state.onForward();
      }
      scheduleRestoreIfUnchanged(prevId, prevPos, targetPos);
    }
  };
  window.addEventListener('popstate', state.listener);
  globalThis.__smWebHistory = state;
}""")
private external fun jsAttachWebHistory(
    onBack: () -> Boolean,
    onForward: () -> Unit,
    onHistoryEntry: (String) -> Unit,
)

@JsFun("""() => {
  const state = globalThis.__smWebHistory;
  if (!state) return;
  if (state.listener) window.removeEventListener('popstate', state.listener);
  if (state.restoreTimer) window.clearTimeout(state.restoreTimer);
  globalThis.__smWebHistory = null;
}""")
private external fun jsDetachWebHistory()

@JsFun("""(enabled, backBlocked, canGoBack, canGoForward, entryIdsCsv, currentEntryId) => {
  const state = globalThis.__smWebHistory;
  if (!state) return;
  const newIds = entryIdsCsv ? entryIdsCsv.split(',') : [];
  const prevIds = state.entryIds;
  state.enabled = enabled;
  state.backBlocked = backBlocked;
  state.canGoBack = canGoBack;
  state.canGoForward = canGoForward;
  state.entryIds = newIds;
  state.currentEntryId = currentEntryId;
  if (!state.initialized) {
    state.initialized = true;
    state.browserEntryId = currentEntryId;
    state.browserPos = 0;
    window.history.replaceState({ __starNav: true, entryId: currentEntryId, pos: 0 }, '');
    return;
  }
  if (state.pendingRestore) {
    if (currentEntryId !== state.pendingRestore.prevId) {
      const targetPos = state.browserPos;
      state.pendingRestore = null;
      if (state.restoreTimer) {
        window.clearTimeout(state.restoreTimer);
        state.restoreTimer = 0;
      }
      if (currentEntryId !== state.browserEntryId) {
        state.browserEntryId = currentEntryId;
        window.history.replaceState({ __starNav: true, entryId: currentEntryId, pos: targetPos }, '');
      }
      return;
    }
    return;
  }
  if (currentEntryId === state.browserEntryId) return;
  const oldIdx = prevIds.indexOf(state.browserEntryId);
  const newIdx = newIds.indexOf(currentEntryId);
  const existedBefore = prevIds.indexOf(currentEntryId) >= 0;
  if (!existedBefore) {
    const nextPos = state.browserPos + 1;
    state.browserEntryId = currentEntryId;
    state.browserPos = nextPos;
    window.history.pushState({ __starNav: true, entryId: currentEntryId, pos: nextPos }, '');
    return;
  }
  if (oldIdx >= 0 && newIdx >= 0 && oldIdx !== newIdx) {
    const delta = newIdx - oldIdx;
    const targetPos = state.browserPos + delta;
    if (targetPos >= 0) {
      state.browserEntryId = currentEntryId;
      state.browserPos = targetPos;
      state.ignoringPopCount += 1;
      window.history.go(delta);
      return;
    }
  }
  state.browserEntryId = currentEntryId;
  window.history.replaceState({ __starNav: true, entryId: currentEntryId, pos: state.browserPos }, '');
}""")
private external fun jsSyncWebHistoryState(
    enabled: Boolean,
    backBlocked: Boolean,
    canGoBack: Boolean,
    canGoForward: Boolean,
    entryIdsCsv: String,
    currentEntryId: String,
)
