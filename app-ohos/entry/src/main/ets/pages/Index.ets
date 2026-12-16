import { ArkUIViewController, Compose } from '@cpf-kmp-cmp/compose';
import { MainArkUIViewController, StarMediaBridge } from 'libentry.so';
import { common } from '@kit.AbilityKit';
import { LocalMediaBridge } from '../localmedia/LocalMediaBridge';
import hilog from '@ohos.hilog';

const DOMAIN: number = 0x0001;
const TAG: string = 'StarMusic';

@Entry
@Component
struct Index {
  private controller: ArkUIViewController | undefined = undefined;
  private mediaBridge: LocalMediaBridge | undefined = undefined;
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
    } catch (e) {
      // 原生库没加载成功时这里会抛异常；静默失败只会看到白屏，所以必须打日志 + 兜底文案
      this.errorMessage = 'Exception creating compose controller: ' + JSON.stringify(e);
      hilog.error(DOMAIN, TAG, this.errorMessage);
    }
  }

  aboutToDisappear(): void {
    this.mediaBridge = undefined;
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

  build() {
    Column() {
      if (this.controller) {
        Compose({
          controller: this.controller,
          libraryName: 'entry',
          onBackPressed: () => {
            return this.controller?.onBackPress() ?? false;
          }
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

  onBackPressed(): boolean {
    return this.controller ? this.controller.onBackPress() : false;
  }
}
