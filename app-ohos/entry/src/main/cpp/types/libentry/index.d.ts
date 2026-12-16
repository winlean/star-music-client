// 控制器的具体类型由壳包（@cpf-kmp-cmp/compose）定义；d.ts 不能 import .ets，因此这里只声明返回对象，
// 由页面转成壳包的 ArkUIViewController，壳包升级新增成员时无需同步这份声明。
// The controller type lives in the shell package; a d.ts may not import .ets, so this only declares an
// object and the page casts it. Shell package upgrades therefore never require syncing this file.

/** 本地媒体通道：Kotlin 发 JSON 请求，ArkTS 处理后再用 StarMediaPickResult 应答。 */
export interface LocalMediaBridge {
  handle(requestId: number, requestJson: string): void;
}

export declare function MainArkUIViewController(): object | null;

/** 注册本地媒体通道；会替换上一次注册的对象。 */
export declare function StarMediaBridge(bridge: LocalMediaBridge): void;

/** 汇报一次请求的结果：requestId 来自 handle，resultJson 为 {@code {status, ...}}。 */
export declare function StarMediaPickResult(requestId: number, resultJson: string): void;
