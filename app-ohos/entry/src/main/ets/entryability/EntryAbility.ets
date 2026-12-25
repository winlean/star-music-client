import { AbilityConstant, ConfigurationConstant, UIAbility, Want } from '@kit.AbilityKit';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { window } from '@kit.ArkUI';
import { deviceInfo } from '@kit.BasicServicesKit';
import { StarFlushPendingWrites, StarOpenExternalUri } from 'libentry.so';
import { destroySharedSystemBridge, detachSystemWindow, getOrCreateSystemBridge } from '../system/SystemBridge';

const DOMAIN = 0x0000;

export default class EntryAbility extends UIAbility {
  onCreate(want: Want, launchParam: AbilityConstant.LaunchParam): void {
    this.context.getApplicationContext().setColorMode(ConfigurationConstant.ColorMode.COLOR_MODE_NOT_SET);
    this.forwardExternalAudioWant(want);
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onCreate');
  }

  onNewWant(want: Want, launchParam: AbilityConstant.LaunchParam): void {
    this.forwardExternalAudioWant(want);
  }

  private forwardExternalAudioWant(want: Want): void {
    const uri = want?.uri;
    if (!uri || uri.length === 0) {
      return;
    }
    try {
      StarOpenExternalUri(uri);
    } catch (error) {
      hilog.warn(DOMAIN, 'testTag', 'Failed to forward external audio uri: %{public}s', JSON.stringify(error));
    }
  }

  onDestroy(): void {
    StarFlushPendingWrites();
    destroySharedSystemBridge();
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onDestroy');
  }

  onWindowStageCreate(windowStage: window.WindowStage): void {
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onWindowStageCreate');
    const bridge = getOrCreateSystemBridge(this.context);
    const mobile = deviceInfo.deviceType === 'phone' || deviceInfo.deviceType === 'tablet';
    if (mobile) {
      // 在 Compose 首次测量前铺满窗口，内容由 WindowInsets 避让，保留系统手势。
      try {
        const mainWindow = windowStage.getMainWindowSync();
        mainWindow.setImmersiveModeEnabledState(true);
        bridge.attachWindow(mainWindow, false);
      } catch (error) {
        hilog.warn(DOMAIN, 'StarMusic', 'Immersive layout unavailable: %{public}s', JSON.stringify(error));
      }
    }

    windowStage.loadContent('pages/Index', (err) => {
      if (err.code) {
        hilog.error(DOMAIN, 'testTag', 'Failed to load the content. Cause: %{public}s', JSON.stringify(err));
        return;
      }
      hilog.info(DOMAIN, 'testTag', 'Succeeded in loading the content.');
      if (mobile) {
        return;
      }
      // 2in1 自由窗口：隐藏系统标题栏中的应用图标和名称，只保留右上角三键；页面铺满整个窗口（安全区由 Compose 内边距处理）。
      try {
        const mainWindow = windowStage.getMainWindowSync();
        mainWindow.setWindowDecorVisible(false);
        bridge.attachWindow(mainWindow, true);
      } catch (error) {
        hilog.warn(DOMAIN, 'testTag', 'Window decoration immersive mode is unavailable: %{public}s', JSON.stringify(error));
      }
    });
  }

  onWindowStageDestroy(): void {
    // Main window is destroyed, release UI related resources
    detachSystemWindow();
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onWindowStageDestroy');
  }

  onForeground(): void {
    // Ability has brought to foreground
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onForeground');
  }

  onBackground(): void {
    // Ability has back to background
    StarFlushPendingWrites();
    hilog.info(DOMAIN, 'testTag', '%{public}s', 'Ability onBackground');
  }
}
