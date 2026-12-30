import { ArkUIViewController, Compose } from '@cpf-kmp-cmp/compose';
import { MainArkUIViewController, StarDetachBridge, StarIapBridge, StarMediaBridge, StarSystemBridge } from 'libentry.so';
import { common } from '@kit.AbilityKit';
import { IapBridge } from '../iap/IapBridge';
import { LocalMediaBridge } from '../localmedia/LocalMediaBridge';
import { getOrCreateSystemBridge, SystemBridge } from '../system/SystemBridge';
import hilog from '@ohos.hilog';

const DOMAIN: number = 0x0001;
const TAG: string = 'StarMusic';

@Entry
@Component
struct Index {
  private controller: ArkUIViewController | undefined = undefined;
  private mediaBridge: LocalMediaBridge | undefined = undefined;
  private systemBridge: SystemBridge | undefined = undefined;
  private iapBridge: IapBridge | undefined = undefined;
  @State errorMessage: string = '';

  aboutToAppear(): void {
    try {
      // 创建 Compose 控制器：Kotlin 侧 @CName("MainArkUIViewController")；类型来自壳包
      const controller = MainArkUIViewController() as ArkUIViewController | null;
      this.controller = controller ?? undefined;
      if (!this.controller) {
        this.errorMessage = 'Compose controller creation failed (returned null)';
        hilog.error(DOMAIN, TAG, this.errorMessage);
      }
      // 本地媒体选择器由 ArkTS 持有系统能力，Kotlin 通过 napi 回调请求它。
      this.registerMediaBridge();
      // 系统能力与 AVSession 播控由单例桥接持有，生命周期对齐 EntryAbility。
      this.registerSystemBridge();
      // 华为 IAP 支付由 ArkTS 持有 UIAbilityContext，Kotlin 通过 napi 发起请求。
      this.registerIapBridge();
    } catch (e) {
      // 原生库没加载成功时这里会抛异常；静默失败只会看到白屏，所以必须打日志 + 兜底文案
      this.errorMessage = 'Exception creating compose controller: ' + JSON.stringify(e);
      hilog.error(DOMAIN, TAG, this.errorMessage);
    }
  }

  aboutToDisappear(): void {
    if (this.mediaBridge) {
      StarDetachBridge(this.mediaBridge);
      this.mediaBridge.dispose();
    }
    this.mediaBridge = undefined;
    if (this.iapBridge) {
      StarDetachBridge(this.iapBridge);
      this.iapBridge.dispose();
    }
    this.iapBridge = undefined;
  }

  private registerMediaBridge(): void {
    try {
      const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
      this.mediaBridge = new LocalMediaBridge(context);
      StarMediaBridge(this.mediaBridge);
      hilog.info(DOMAIN, TAG, 'local media bridge registered');
    } catch (e) {
      // 选择器不可用不应拖垮播放器；Kotlin 侧会在导入时给出明确提示。
      hilog.error(DOMAIN, TAG, 'Local media bridge registration failed: ' + JSON.stringify(e));
    }
  }

  private registerSystemBridge(): void {
    try {
      const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
      this.systemBridge = getOrCreateSystemBridge(context);
      StarSystemBridge(this.systemBridge);
      this.systemBridge.observeSpatialAudio();
      hilog.info(DOMAIN, TAG, 'system bridge registered');
    } catch (e) {
      hilog.error(DOMAIN, TAG, 'System bridge registration failed: ' + JSON.stringify(e));
    }
  }

  private registerIapBridge(): void {
    try {
      const context = this.getUIContext().getHostContext() as common.UIAbilityContext;
      this.iapBridge = new IapBridge(context);
      StarIapBridge(this.iapBridge);
      hilog.info(DOMAIN, TAG, 'iap bridge registered');
    } catch (e) {
      hilog.error(DOMAIN, TAG, 'IAP bridge registration failed: ' + JSON.stringify(e));
    }
  }

  build() {
    Column() {
      if (this.controller) {
        Compose({
          controller: this.controller,
          libraryName: 'entry',
          // Compose 未消费时交还系统，避免重新进入同一个 controller。
          onBackPressed: () => false
        })
      } else {
        Text(this.errorMessage)
          .fontSize(14)
          .fontColor('#CC0000')
          .padding(16)
      }
    }
    .width('100%')
    .height('100%')
  }

  onPageShow(): void {
    this.controller?.onPageShow();
  }

  onPageHide(): void {
    this.controller?.onPageHide();
  }

  onBackPress(): boolean {
    return this.controller?.onBackPress() ?? false;
  }
}
