// 控制器的具体类型由壳包（@cpf-kmp-cmp/compose）定义；d.ts 不能 import .ets，因此这里只声明返回对象，
// 由页面转成壳包的 ArkUIViewController，壳包升级新增成员时无需同步这份声明。
// The controller type lives in the shell package; a d.ts may not import .ets, so this only declares an
// object and the page casts it. Shell package upgrades therefore never require syncing this file.

/** 本地媒体通道：Kotlin 发 JSON 请求，ArkTS 处理后再用 StarMediaPickResult 应答。 */
export interface LocalMediaBridge {
  handle(requestId: number, requestJson: string): void;
}

/** 系统能力与播控通道：曲目信息走 JSON，进度直接传数值和布尔值。 */
export interface SystemBridge {
  handle(commandJson: string): void;
  handlePlayback(positionMs: number, playing: boolean, speed: number): void;
}

/** 华为 IAP 支付通道：Kotlin 发 JSON 请求，ArkTS 处理后再用 StarIapResult 应答。 */
export interface IapBridge {
  handle(requestId: number, requestJson: string): void;
}

export declare function StarDetachBridge(bridge: object): void;

export declare function MainArkUIViewController(): object | null;

/** 注册本地媒体通道；会替换上一次注册的对象。 */
export declare function StarMediaBridge(bridge: LocalMediaBridge): void;

/** 汇报一次请求的结果：requestId 来自 handle，resultJson 为 {@code {status, ...}}。 */
export declare function StarMediaPickResult(requestId: number, resultJson: string): void;

/** 注册系统能力与 AVSession 播控通道；会替换上一次注册的对象。 */
export declare function StarSystemBridge(bridge: SystemBridge): void;

/** 1 = yes, 0 = no, -1 = unavailable. */
export declare function StarSpatialAudioStatus(supported: number, enabled: number): void;

/** 转发来自系统播控中心的媒体控制命令（play/pause/stop/playNext/playPrevious/seek）。 */
export declare function StarMediaSessionCommand(action: string, positionMs: number): void;

/** 通知 Kotlin 侧在退后台或退出前异步刷写业务库与键值存储。 */
export declare function StarFlushPendingWrites(): void;

/** 通知 Kotlin 侧临时播放外部（viewData）传入的音频文件 URI。 */
export declare function StarOpenExternalUri(uri: string): void;

/** 注册华为 IAP 支付通道；会替换上一次注册的对象。 */
export declare function StarIapBridge(bridge: IapBridge): void;

/** 汇报一次 IAP 请求的结果：requestId 来自 handle，resultJson 为 {@code {status, ...}}。 */
export declare function StarIapResult(requestId: number, resultJson: string): void;
