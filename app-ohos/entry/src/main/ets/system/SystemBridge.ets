import { common, ConfigurationConstant, Want, wantAgent, WantAgent } from '@kit.AbilityKit';
import { audio } from '@kit.AudioKit';
import { avSession } from '@kit.AVSessionKit';
import { backgroundTaskManager } from '@kit.BackgroundTasksKit';
import { pasteboard } from '@kit.BasicServicesKit';
import { fileIo } from '@kit.CoreFileKit';
import { image } from '@kit.ImageKit';
import { util } from '@kit.ArkTS';
import { window } from '@kit.ArkUI';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { StarDetachBridge, StarFlushPendingWrites, StarMediaSessionCommand, StarSpatialAudioStatus } from 'libentry.so';

const DOMAIN: number = 0x0001;
const TAG: string = 'StarMusicSystem';

interface SystemCommand {
  op?: string;
  text?: string;
  enabled?: boolean;
  navigationLight?: boolean;
  hasSong?: boolean;
  assetId?: string;
  title?: string;
  artist?: string;
  album?: string;
  coverUrl?: string;
  durationMs?: number;
  positionMs?: number;
  playing?: boolean;
  speed?: number;
}

/**
 * 鸿蒙系统能力与 AVSession 播控桥接。
 *
 * 负责打开链接/邮件、剪贴板、屏幕常亮、退出应用，以及 AVSession（控制中心、锁屏卡片、耳机按键）
 * 与 audioPlayback 后台长时任务。单例由 EntryAbility.onDestroy() 统一释放，避免页面切换误杀后台播放。
 */
export class SystemBridge {
  private readonly context: common.UIAbilityContext;
  private session: avSession.AVSession | undefined = undefined;
  private sessionPromise: Promise<avSession.AVSession | undefined> | undefined = undefined;
  private lastAssetId: string = '';
  private lastTitle: string = '';
  private lastArtist: string = '';
  private lastAlbum: string = '';
  private lastDurationMs: number = -1;
  private lastCoverUrl: string = '';
  private lastMetadata: avSession.AVMetadata | undefined = undefined;
  private lastMediaImage: image.PixelMap | undefined = undefined;
  private coverVersion: number = 0;
  private currentTrack: SystemCommand | undefined = undefined;
  private pendingProgress: SystemCommand | undefined = undefined;
  private playbackQueue: Promise<void> = Promise.resolve();
  private keepScreenOnQueue: Promise<void> = Promise.resolve();
  private mainWindow: window.Window | undefined = undefined;
  private windowDecorHidden: boolean = false;
  private statusLight: boolean;
  private navigationLight: boolean;
  private backgroundRunning: boolean = false;
  private destroyed: boolean = false;

  private spatialManager?: audio.AudioSpatializationManager;
  private routingManager?: audio.AudioRoutingManager;
  private musicRenderer?: audio.AudioRendererInfo;
  private readonly onSpatialChange = (_enabled: boolean): void => this.refreshSpatialAudio();
  private readonly onMusicRouteChange = (_devices: audio.AudioDeviceDescriptors): void => this.refreshSpatialAudio();

  // Spatialization is optional. Neither a missing property nor a failed query means "off".
  observeSpatialAudio(): void {
    if (this.destroyed || !canIUse('SystemCapability.Multimedia.Audio.Core') ||
      !canIUse('SystemCapability.Multimedia.Audio.Spatialization')) {
      return;
    }
    if (!this.musicRenderer) {
      this.musicRenderer = { usage: audio.StreamUsage.STREAM_USAGE_MUSIC, rendererFlags: 0 };
    }
    if (!this.spatialManager) {
      try {
        const manager = audio.getAudioManager().getSpatializationManager();
        manager.on('spatializationEnabledChangeForCurrentDevice', this.onSpatialChange);
        this.spatialManager = manager;
      } catch (_) {
        hilog.debug(DOMAIN, TAG, 'Spatial audio switch unavailable');
      }
    }
    if (!this.routingManager) {
      try {
        const manager = audio.getAudioManager().getRoutingManager();
        manager.on('preferOutputDeviceChangeForRendererInfo', this.musicRenderer, this.onMusicRouteChange);
        this.routingManager = manager;
      } catch (_) {
        hilog.debug(DOMAIN, TAG, 'Music routing unavailable');
      }
    }
    this.refreshSpatialAudio();
  }

  private refreshSpatialAudio(): void {
    if (this.destroyed || !this.musicRenderer) {
      return;
    }
    let supported: boolean | undefined = undefined;
    let enabled: boolean | undefined = undefined;
    try {
      const devices = this.routingManager?.getPreferredOutputDeviceForRendererInfoSync(this.musicRenderer);
      if (devices && devices.length > 0) {
        supported = devices[0].spatializationSupported;
      }
    } catch (_) {
      hilog.debug(DOMAIN, TAG, 'No preferred music device');
    }
    try {
      enabled = this.spatialManager?.isSpatializationEnabledForCurrentDevice();
    } catch (_) {
      hilog.debug(DOMAIN, TAG, 'Cannot query spatial audio switch');
    }
    StarSpatialAudioStatus(supported === undefined ? -1 : (supported ? 1 : 0),
      enabled === undefined ? -1 : (enabled ? 1 : 0));
  }

  constructor(context: common.UIAbilityContext) {
    this.context = context;
    this.statusLight = context.config.colorMode !== ConfigurationConstant.ColorMode.COLOR_MODE_DARK;
    this.navigationLight = this.statusLight;
  }

  handle(commandJson: string): void {
    let command: SystemCommand;
    try {
      command = JSON.parse(commandJson) as SystemCommand;
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'Invalid system command JSON: %{public}s', JSON.stringify(error));
      return;
    }
    switch (command.op) {
      case 'openUrl':
        if (command.text) {
          this.openUri(command.text, true);
        }
        break;
      case 'openMail':
        if (command.text) {
          const uri = command.text.startsWith('mailto:') ? command.text : `mailto:${command.text}`;
          this.openUri(uri, false);
        }
        break;
      case 'copyText':
        this.copyText(command.text ?? '');
        break;
      case 'keepScreenOn':
        this.setKeepScreenOn(command.enabled === true);
        break;
      case 'systemBarStyle':
        this.statusLight = command.enabled === true;
        this.navigationLight = command.navigationLight ?? this.statusLight;
        this.applyWindowStyle();
        break;
      case 'exitApp':
        void this.exitApp();
        break;
      case 'updatePlayback':
        this.currentTrack = command.hasSong ? command : undefined;
        this.pendingProgress = undefined;
        this.enqueuePlayback(command);
        break;
      default:
        break;
    }
  }

  async destroy(): Promise<void> {
    if (this.destroyed) {
      return;
    }
    this.destroyed = true;
    try {
      this.spatialManager?.off('spatializationEnabledChangeForCurrentDevice', this.onSpatialChange);
    } catch (_) {
      hilog.debug(DOMAIN, TAG, 'Spatial audio listener already detached');
    }
    try {
      this.routingManager?.off('preferOutputDeviceChangeForRendererInfo', this.onMusicRouteChange);
    } catch (_) {
      hilog.debug(DOMAIN, TAG, 'Music route listener already detached');
    }
    StarDetachBridge(this);
    this.currentTrack = undefined;
    this.pendingProgress = undefined;
    this.coverVersion++;
    await this.playbackQueue;
    await this.stopBackgroundTask();
    this.releaseMediaImage();
    this.lastMetadata = undefined;
    this.mainWindow = undefined;
    const session = this.session;
    this.session = undefined;
    this.sessionPromise = undefined;
    if (session) {
      try {
        session.off('play');
        session.off('pause');
        session.off('stop');
        session.off('playNext');
        session.off('playPrevious');
        session.off('seek');
        await session.deactivate();
        await session.destroy();
      } catch (error) {
        hilog.warn(DOMAIN, TAG, 'Failed to destroy AVSession: %{public}s', JSON.stringify(error));
      }
    }
  }

  private openUri(uri: string, browsable: boolean): void {
    const want: Want = browsable
      ? { action: 'ohos.want.action.viewData', entities: ['entity.system.browsable'], uri: uri }
      : { action: 'ohos.want.action.viewData', uri: uri };
    this.context.startAbility(want).catch((error: object) => {
      hilog.error(DOMAIN, TAG, 'startAbility failed for %{public}s: %{public}s', uri, JSON.stringify(error));
    });
  }

  private copyText(text: string): void {
    try {
      const data = pasteboard.createData(pasteboard.MIMETYPE_TEXT_PLAIN, text);
      pasteboard.getSystemPasteboard().setData(data).catch((error: object) => {
        hilog.error(DOMAIN, TAG, 'pasteboard setData failed: %{public}s', JSON.stringify(error));
      });
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'pasteboard createData failed: %{public}s', JSON.stringify(error));
    }
  }

  private setKeepScreenOn(enabled: boolean): void {
    this.keepScreenOnQueue = this.keepScreenOnQueue
      .then(async () => {
        const win = await this.getMainWindow();
        if (win) {
          await win.setWindowKeepScreenOn(enabled);
        }
      })
      .catch((error: object) => {
        hilog.warn(DOMAIN, TAG, 'setWindowKeepScreenOn failed: %{public}s', JSON.stringify(error));
      });
  }

  private async getMainWindow(): Promise<window.Window | undefined> {
    if (this.mainWindow) {
      return this.mainWindow;
    }
    try {
      // 保持亮屏的异步查询不能覆盖后来由 WindowStage 绑定的主窗口。
      const win = await window.getLastWindow(this.context);
      return this.destroyed ? undefined : (this.mainWindow ?? win);
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'getLastWindow failed: %{public}s', JSON.stringify(error));
      return undefined;
    }
  }

  attachWindow(mainWindow: window.Window, decorHidden: boolean): void {
    this.mainWindow = mainWindow;
    this.windowDecorHidden = decorHidden;
    this.applyWindowStyle();
  }

  detachWindow(): void {
    this.mainWindow = undefined;
  }

  private applyWindowStyle(): void {
    const win = this.mainWindow;
    if (!win || this.destroyed) {
      return;
    }
    if (this.windowDecorHidden) {
      this.applyDecorButtonStyle(win, this.statusLight);
      return;
    }
    win.setWindowSystemBarProperties({
      statusBarColor: '#00000000',
      navigationBarColor: '#00000000',
      statusBarContentColor: this.statusLight ? '#FF000000' : '#FFFFFFFF',
      navigationBarContentColor: this.navigationLight ? '#FF000000' : '#FFFFFFFF',
    }).catch((error: object) => {
      hilog.warn(DOMAIN, TAG, 'setWindowSystemBarProperties failed: %{public}s', JSON.stringify(error));
    });
  }

  private applyDecorButtonStyle(mainWindow: window.Window, lightSurface: boolean): void {
    try {
      mainWindow.setDecorButtonStyle({
        colorMode: lightSurface
          ? ConfigurationConstant.ColorMode.COLOR_MODE_LIGHT
          : ConfigurationConstant.ColorMode.COLOR_MODE_DARK,
      });
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'setDecorButtonStyle failed: %{public}s', JSON.stringify(error));
    }
  }

  private async exitApp(): Promise<void> {
    StarFlushPendingWrites();
    await this.destroy();
    try {
      await this.context.terminateSelf();
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'terminateSelf failed: %{public}s', JSON.stringify(error));
    }
  }

  private async ensureSession(): Promise<avSession.AVSession | undefined> {
    if (this.destroyed) {
      return undefined;
    }
    if (this.session) {
      return this.session;
    }
    if (this.sessionPromise) {
      return this.sessionPromise;
    }
    this.sessionPromise = (async () => {
      try {
        const session = await avSession.createAVSession(this.context, 'StarMusic', 'audio');
        session.on('play', () => StarMediaSessionCommand('play', 0));
        session.on('pause', () => StarMediaSessionCommand('pause', 0));
        session.on('stop', () => StarMediaSessionCommand('stop', 0));
        session.on('playNext', () => StarMediaSessionCommand('playNext', 0));
        session.on('playPrevious', () => StarMediaSessionCommand('playPrevious', 0));
        session.on('seek', (time: number) => StarMediaSessionCommand('seek', Math.max(0, Math.round(time))));
        await session.activate();
        if (this.destroyed) {
          await session.deactivate();
          await session.destroy();
          return undefined;
        }
        this.session = session;
        return session;
      } catch (error) {
        hilog.error(DOMAIN, TAG, 'createAVSession failed: %{public}s', JSON.stringify(error));
        this.sessionPromise = undefined;
        return undefined;
      }
    })();
    return this.sessionPromise;
  }

  // Coalesce adjacent progress ticks only. Track, pause and speed changes are ordering barriers.
  handlePlayback(positionMs: number, playing: boolean, speed: number): void {
    const track = this.currentTrack;
    if (this.destroyed || !track) {
      return;
    }
    const pending = this.pendingProgress;
    if (pending && pending.playing === playing && pending.speed === speed) {
      pending.positionMs = positionMs;
      return;
    }
    const state: SystemCommand = {
      hasSong: true, assetId: track.assetId, title: track.title, artist: track.artist,
      album: track.album, coverUrl: track.coverUrl, durationMs: track.durationMs,
      positionMs: positionMs, playing: playing, speed: speed,
    };
    this.pendingProgress = state;
    this.enqueuePlayback(state);
  }

  private enqueuePlayback(command: SystemCommand): void {
    this.playbackQueue = this.playbackQueue
      .then(() => {
        if (this.pendingProgress === command) {
          this.pendingProgress = undefined;
        }
        return this.updatePlayback(command);
      })
      .catch((error: object) => {
        hilog.warn(DOMAIN, TAG, 'Queued updatePlayback failed: %{public}s', JSON.stringify(error));
      });
  }

  private async updatePlayback(command: SystemCommand): Promise<void> {
    if (this.destroyed) {
      return;
    }
    const hasSong = command.hasSong === true;
    const playing = command.playing === true;
    if (!hasSong) {
      this.lastAssetId = '';
      this.lastTitle = '';
      this.lastArtist = '';
      this.lastAlbum = '';
      this.lastDurationMs = -1;
      this.lastCoverUrl = '';
      this.lastMetadata = undefined;
      this.coverVersion++;
      this.releaseMediaImage();
      await this.stopBackgroundTask();
      if (this.session) {
        try {
          await this.session.setAVPlaybackState({
            state: avSession.PlaybackState.PLAYBACK_STATE_IDLE,
            speed: 0.0,
          });
        } catch (error) {
          hilog.warn(DOMAIN, TAG, 'setAVPlaybackState(IDLE) failed: %{public}s', JSON.stringify(error));
        }
      }
      return;
    }

    const session = await this.ensureSession();
    if (!session || this.destroyed) {
      return;
    }
    if (playing) {
      await this.startBackgroundTask();
    } else {
      await this.stopBackgroundTask();
    }

    const assetId = command.assetId ?? '';
    const title = command.title ?? '';
    const artist = command.artist ?? '';
    const album = command.album ?? '';
    const durationMs = Math.max(0, Math.round(command.durationMs ?? 0));
    const coverUrl = command.coverUrl ?? '';
    const coverChanged = coverUrl !== this.lastCoverUrl;
    const metadataChanged =
      assetId !== this.lastAssetId ||
      title !== this.lastTitle ||
      artist !== this.lastArtist ||
      album !== this.lastAlbum ||
      durationMs !== this.lastDurationMs;
    if (metadataChanged || coverChanged) {
      this.lastAssetId = assetId;
      this.lastTitle = title;
      this.lastArtist = artist;
      this.lastAlbum = album;
      this.lastDurationMs = durationMs;
      this.lastCoverUrl = coverUrl;
      if (coverChanged) {
        this.coverVersion++;
        this.releaseMediaImage();
      }
      const coverVersion = this.coverVersion;
      const metadata: avSession.AVMetadata = {
        assetId: assetId.length > 0 ? assetId : 'track',
        title: title,
        artist: artist,
        album: album,
        duration: durationMs,
      };
      if (this.lastMediaImage) {
        metadata.mediaImage = this.lastMediaImage;
      }
      this.lastMetadata = metadata;
      try {
        await session.setAVMetadata(metadata);
      } catch (error) {
        hilog.warn(DOMAIN, TAG, 'setAVMetadata failed: %{public}s', JSON.stringify(error));
      }
      if (coverChanged && coverUrl.length > 0) {
        void this.loadAndApplyCover(session, coverVersion, coverUrl);
      }
    }

    const playbackSpeed = playing
      ? (typeof command.speed === 'number' && Number.isFinite(command.speed) && command.speed > 0 ? command.speed : 1.0)
      : 0.0;
    try {
      await session.setAVPlaybackState({
        state: playing ? avSession.PlaybackState.PLAYBACK_STATE_PLAY : avSession.PlaybackState.PLAYBACK_STATE_PAUSE,
        position: {
          elapsedTime: Math.max(0, Math.round(command.positionMs ?? 0)),
          updateTime: Date.now(),
        },
        speed: playbackSpeed,
      });
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'setAVPlaybackState failed: %{public}s', JSON.stringify(error));
    }
  }

  private async loadAndApplyCover(
    session: avSession.AVSession,
    version: number,
    coverUrl: string,
  ): Promise<void> {
    let pixelMap: image.PixelMap | undefined = undefined;
    try {
      pixelMap = await this.decodeCoverPixelMap(coverUrl);
      if (!pixelMap) {
        return;
      }
      const baseMetadata = this.lastMetadata;
      if (version !== this.coverVersion || this.destroyed || !baseMetadata) {
        await pixelMap.release();
        pixelMap = undefined;
        return;
      }
      const updated: avSession.AVMetadata = {
        assetId: baseMetadata.assetId,
        title: baseMetadata.title,
        artist: baseMetadata.artist,
        album: baseMetadata.album,
        duration: baseMetadata.duration,
        mediaImage: pixelMap,
      };
      await session.setAVMetadata(updated);
      if (version !== this.coverVersion || this.destroyed) {
        await pixelMap.release();
        pixelMap = undefined;
        return;
      }
      this.lastMetadata = updated;
      const previous = this.lastMediaImage;
      this.lastMediaImage = pixelMap;
      pixelMap = undefined;
      if (previous) {
        void previous.release().catch(() => { /* ignore */ });
      }
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'AVSession cover update failed: %{public}s', JSON.stringify(error));
    } finally {
      if (pixelMap) {
        void pixelMap.release().catch(() => { /* ignore */ });
      }
    }
  }

  private async decodeCoverPixelMap(coverUrl: string): Promise<image.PixelMap | undefined> {
    let source: image.ImageSource | undefined = undefined;
    let file: fileIo.File | undefined = undefined;
    try {
      if (coverUrl.startsWith('http://') || coverUrl.startsWith('https://')) {
        // HTTP(S) 封面统一在 Kotlin 侧经 Ktor 下载后以本地路径传入。
        return undefined;
      } else if (coverUrl.startsWith('data:')) {
        const comma = coverUrl.indexOf(',');
        if (comma < 0) {
          return undefined;
        }
        const helper = new util.Base64Helper();
        const bytes = helper.decodeSync(coverUrl.substring(comma + 1));
        if (bytes.byteLength === 0) {
          return undefined;
        }
        source = image.createImageSource(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
      } else {
        file = await fileIo.open(coverUrl, fileIo.OpenMode.READ_ONLY);
        source = image.createImageSource(file.fd);
      }
      const info = await source.getImageInfo();
      const maxEdge = 512;
      if (info.size.width > maxEdge || info.size.height > maxEdge) {
        const scale = maxEdge / Math.max(info.size.width, info.size.height);
        return await source.createPixelMap({
          desiredSize: {
            width: Math.max(1, Math.round(info.size.width * scale)),
            height: Math.max(1, Math.round(info.size.height * scale)),
          },
        });
      }
      return await source.createPixelMap();
    } finally {
      if (source) {
        void source.release().catch(() => { /* ignore */ });
      }
      if (file) {
        try { await fileIo.close(file); } catch (_err) { /* ignore */ }
      }
    }
  }

  private releaseMediaImage(): void {
    const previous = this.lastMediaImage;
    this.lastMediaImage = undefined;
    if (previous) {
      void previous.release().catch(() => { /* ignore */ });
    }
  }

  private async startBackgroundTask(): Promise<void> {
    if (this.backgroundRunning || this.destroyed) {
      return;
    }
    try {
      const wantAgentInfo: wantAgent.WantAgentInfo = {
        wants: [
          {
            bundleName: this.context.abilityInfo.bundleName,
            abilityName: this.context.abilityInfo.name,
          },
        ],
        actionType: wantAgent.OperationType.START_ABILITY,
        requestCode: 0,
        wantAgentFlags: [wantAgent.WantAgentFlags.UPDATE_PRESENT_FLAG],
      };
      const agent: WantAgent = await wantAgent.getWantAgent(wantAgentInfo);
      await backgroundTaskManager.startBackgroundRunning(
        this.context,
        backgroundTaskManager.BackgroundMode.AUDIO_PLAYBACK,
        agent,
      );
      this.backgroundRunning = true;
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'startBackgroundRunning failed: %{public}s', JSON.stringify(error));
    }
  }

  private async stopBackgroundTask(): Promise<void> {
    if (!this.backgroundRunning) {
      return;
    }
    this.backgroundRunning = false;
    try {
      await backgroundTaskManager.stopBackgroundRunning(this.context);
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'stopBackgroundRunning failed: %{public}s', JSON.stringify(error));
    }
  }
}

let sharedSystemBridge: SystemBridge | undefined = undefined;

export function getOrCreateSystemBridge(context: common.UIAbilityContext): SystemBridge {
  if (!sharedSystemBridge) {
    sharedSystemBridge = new SystemBridge(context);
  }
  return sharedSystemBridge;
}

export function detachSystemWindow(): void {
  sharedSystemBridge?.detachWindow();
}

export function destroySharedSystemBridge(): void {
  const bridge = sharedSystemBridge;
  sharedSystemBridge = undefined;
  if (bridge) {
    void bridge.destroy();
  }
}
