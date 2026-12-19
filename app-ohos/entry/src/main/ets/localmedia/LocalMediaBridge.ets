import { common } from '@kit.AbilityKit';
import { fileIo, fileShare, fileUri, ListFileOptions, picker } from '@kit.CoreFileKit';
import { BusinessError } from '@kit.BasicServicesKit';
import { http } from '@kit.NetworkKit';
import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { huks } from '@kit.UniversalKeystoreKit';
import { util } from '@kit.ArkTS';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { StarMediaPickResult } from 'libentry.so';

/**
 * 鸿蒙本地媒体访问通道：系统 Picker 选择 + 按 URI 访问原文件（不复制）。
 *
 * Compose 侧通过 napi 发 JSON 请求，这里按 op 分派并异步回 `StarMediaPickResult`。四个能力：
 * - pick：打开系统选择器，返回文件/文件夹 URI，并立刻把授权持久化；
 * - expand：把 URI 列表展开成音频文件列表（文件夹递归），带 size/mtime；
 * - fd：把 URI 打开成 `File` 并返回 `/proc/self/fd/<fd>`，TagLib 与解码器都按这个路径读；
 * - activate：应用重启后重新激活已持久化的授权，并报告失效的 URI。
 *
 * 之所以要 `fd` 这一跳：授权只落在 URI 上（实测原路径 directAccess=false），而标签库与解码器只接受路径。
 * HarmonyOS access channel for local media: the system picker plus URI access to the original files.
 * Compose sends JSON requests over napi; each op answers asynchronously. The fd hop exists because the
 * grant only covers the URI (the real path is not accessible) while TagLib and the decoder need a path.
 */

const DOMAIN: number = 0x0001;
const TAG: string = 'StarMusicMedia';
const KIND_DIRECTORY: number = 1;
const MAX_SELECTION: number = 500;
/** 兼容旧调用方的兜底；正常由 Kotlin PlaybackFormats 随 pick/expand 请求传 suffixes。 */
const FALLBACK_AUDIO_SUFFIXES: string[] = [
  'mp3', 'm4a', 'aac', 'flac', 'wav', 'ogg', 'opus', 'aiff', 'aif', 'mka',
];
/** 用户取消选择时系统返回的错误码。 / Error code the system returns when the user cancels. */
const CODE_USER_CANCELLED: number = 13900042;
/** HUKS 查询不存在的 key 时返回的错误码。 / HUKS error when the queried key does not exist. */
const CODE_HUKS_KEY_NOT_EXIST: number = 12000011;
/** fd 租约：交给 Kotlin 的路径只需活到对方把文件真正打开为止。 */
const FD_LEASE_MS: number = 30_000;
const FD_SWEEP_MS: number = 10_000;
const FD_MAX: number = 32;

interface Request {
  op: string;
  kind?: number;
  suffixes?: string[];
  uri?: string;
  uris?: string[];
  method?: string;
  url?: string;
  headers?: Record<string, string>;
  body?: string;
  store?: string;
  value?: string;
}

interface Entry {
  uri: string;
  name: string;
  size: number;
  mtime: number;
}

interface Reply {
  status: string;
  httpCode?: number;
  body?: string;
  paths?: string[];
  entries?: Entry[];
  missing?: string[];
  failed?: string[];
  path?: string;
  message?: string;
  code?: string;
  value?: string;
}

class FdLease {
  readonly file: fileIo.File;
  expiresAt: number;

  constructor(file: fileIo.File, expiresAt: number) {
    this.file = file;
    this.expiresAt = expiresAt;
  }
}

/** 按 URI 复用打开的 fd，空闲超时后关闭。返回的 /proc 路径只是一次性打开句柄，不能缓存后重开。 */
class FdPool {
  private leases: Map<string, FdLease> = new Map<string, FdLease>();

  acquire(uri: string): string {
    const existing = this.leases.get(uri);
    if (existing !== undefined) {
      existing.expiresAt = Date.now() + FD_LEASE_MS;
      return `/proc/self/fd/${existing.file.fd}`;
    }
    this.makeRoom();
    const file = fileIo.openSync(uri, fileIo.OpenMode.READ_ONLY);
    this.leases.set(uri, new FdLease(file, Date.now() + FD_LEASE_MS));
    return `/proc/self/fd/${file.fd}`;
  }

  sweep(): void {
    const now = Date.now();
    const expired: string[] = [];
    this.leases.forEach((lease: FdLease, uri: string) => {
      if (lease.expiresAt <= now) {
        expired.push(uri);
      }
    });
    for (const uri of expired) {
      this.close(uri);
    }
  }

  private makeRoom(): void {
    if (this.leases.size < FD_MAX) {
      return;
    }
    const now = Date.now();
    let victim: string | undefined = undefined;
    let oldest = Number.MAX_SAFE_INTEGER;
    this.leases.forEach((lease: FdLease, uri: string) => {
      if (lease.expiresAt <= now && lease.expiresAt < oldest) {
        victim = uri;
        oldest = lease.expiresAt;
      }
    });
    if (victim !== undefined) {
      this.close(victim);
    }
  }

  private close(uri: string): void {
    const lease = this.leases.get(uri);
    if (lease === undefined) {
      return;
    }
    this.leases.delete(uri);
    try {
      fileIo.closeSync(lease.file);
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'close fd failed: %{public}s', describeError(error as Error));
    }
  }
}

export class LocalMediaBridge {
  private readonly context: common.UIAbilityContext;
  private readonly pool: FdPool = new FdPool();

  constructor(context: common.UIAbilityContext) {
    this.context = context;
    setInterval(() => this.pool.sweep(), FD_SWEEP_MS);
  }

  /** 由 Kotlin 通过 napi 调用；立即返回，结果通过 StarMediaPickResult 异步送回。 */
  handle(requestId: number, requestJson: string): void {
    this.dispatch(requestId, requestJson).catch((error: Error) => {
      hilog.error(DOMAIN, TAG, 'request failed: %{public}s', describeError(error as Error));
      reply(requestId, { status: 'failed', message: describeError(error as Error) });
    });
  }

  private async dispatch(requestId: number, requestJson: string): Promise<void> {
    const request = JSON.parse(requestJson) as Request;
    hilog.info(DOMAIN, TAG, 'op=%{public}s', request.op);
    if (request.op === 'pick') {
      await this.doPick(requestId, request.kind === undefined ? 0 : request.kind, suffixesOf(request));
      return;
    }
    if (request.op === 'expand') {
      const entries: Entry[] = [];
      const failed: string[] = [];
      this.expandInto(request.uris === undefined ? [] : request.uris, entries, failed, suffixesOf(request));
      hilog.info(DOMAIN, TAG, 'expanded to %{public}d file(s), failed %{public}d', entries.length, failed.length);
      reply(requestId, { status: 'ok', entries: entries, failed: failed });
      return;
    }
    if (request.op === 'fd') {
      reply(requestId, { status: 'ok', path: this.pool.acquire(request.uri === undefined ? '' : request.uri) });
      return;
    }
    if (request.op === 'http') {
      await this.doHttp(requestId, request);
      return;
    }
    if (request.op === 'credential-encrypt' || request.op === 'credential-decrypt') {
      await this.doCredential(requestId, request);
      return;
    }
    if (request.op === 'persist') {
      reply(requestId, { status: (await this.persist(request.uris === undefined ? [] : request.uris)) ? 'ok' : 'failed' });
      return;
    }
    if (request.op === 'activate') {
      reply(requestId, { status: 'ok', missing: await this.activate(request.uris === undefined ? [] : request.uris) });
      return;
    }
    reply(requestId, { status: 'failed', code: 'unknown_op', message: `Unknown op: ${request.op}` });
  }

  /**
   * JSON HTTP 通道：鸿蒙 Network Kit 的 C API 不能带请求体，账户/曲库接口一律走这里。
   * 只用于控制面 JSON（小响应）；媒体字节仍走 OhosMediaHttpTransport。
   */
  private async doHttp(requestId: number, request: Request): Promise<void> {
    const url = request.url === undefined ? '' : request.url;
    const method = (request.method === undefined ? 'POST' : request.method).toUpperCase();
    if (url === '') {
      reply(requestId, { status: 'failed', message: 'http url is required' });
      return;
    }
    const client = http.createHttp();
    try {
      const headers: Record<string, string> = {};
      const source: Record<string, string> = request.headers === undefined ? {} : request.headers;
      const keys = Object.keys(source);
      for (let i = 0; i < keys.length; i++) {
        headers[keys[i].toLowerCase()] = source[keys[i]];
      }
      const response = await client.request(url, {
        method: (method as http.RequestMethod),
        header: headers,
        extraData: request.body === undefined ? '' : request.body,
        expectDataType: http.HttpDataType.STRING,
        connectTimeout: 15000,
        readTimeout: 20000,
      });
      const text = response.result === undefined || response.result === null ? '' : `${response.result}`;
      reply(requestId, { status: 'ok', httpCode: response.responseCode, body: text });
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'http failed: %{public}s', describeError(error as Error));
      reply(requestId, { status: 'failed', message: describeError(error as Error) });
    } finally {
      client.destroy();
    }
  }

  /**
   * 认证凭据加解密：主密钥由 HUKS 生成并驻留在系统密钥库中，应用侧只持有密钥别名，
   * 无法导出或读取原始密钥字节。密文由 Kotlin 写入 Storm。
   * 密文格式 v1:<base64(iv[12] + ciphertext + authTag[16])>。
   */
  private async doCredential(requestId: number, request: Request): Promise<void> {
    const store = request.store === undefined ? '' : request.store;
    const value = request.value === undefined ? '' : request.value;
    if (store === '') {
      reply(requestId, { status: 'failed', message: 'credential store name is required' });
      return;
    }
    try {
      const alias = `star_music_key:${store}`;
      await this.ensureCredentialKey(alias);
      if (request.op === 'credential-encrypt') {
        const iv = cryptoFramework.createRandom().generateRandomSync(12).data;
        const plain: Uint8Array = new util.TextEncoder().encodeInto(value);
        const properties: huks.HuksParam[] = [
          { tag: huks.HuksTag.HUKS_TAG_ALGORITHM, value: huks.HuksKeyAlg.HUKS_ALG_AES },
          { tag: huks.HuksTag.HUKS_TAG_KEY_SIZE, value: huks.HuksKeySize.HUKS_AES_KEY_SIZE_256 },
          { tag: huks.HuksTag.HUKS_TAG_PURPOSE, value: huks.HuksKeyPurpose.HUKS_KEY_PURPOSE_ENCRYPT },
          { tag: huks.HuksTag.HUKS_TAG_PADDING, value: huks.HuksKeyPadding.HUKS_PADDING_NONE },
          { tag: huks.HuksTag.HUKS_TAG_BLOCK_MODE, value: huks.HuksCipherMode.HUKS_MODE_GCM },
          { tag: huks.HuksTag.HUKS_TAG_NONCE, value: iv },
        ];
        const options: huks.HuksOptions = { properties: properties, inData: plain };
        const session = await huks.initSession(alias, options);
        const encrypted = await huks.finishSession(session.handle, options);
        const cipherWithTag = encrypted.outData as Uint8Array;
        if (cipherWithTag.length < 16) {
          throw new Error('HUKS GCM output is too short');
        }
        const payload = new Uint8Array(iv.length + cipherWithTag.length);
        payload.set(iv, 0);
        payload.set(cipherWithTag, iv.length);
        const encoded = new util.Base64Helper().encodeToStringSync(payload);
        reply(requestId, { status: 'ok', value: `v1:${encoded}` });
        return;
      }
      if (!value.startsWith('v1:')) {
        reply(requestId, { status: 'failed', message: 'unsupported credential format' });
        return;
      }
      const bytes = new util.Base64Helper().decodeSync(value.substring(3));
      if (bytes.length <= 28) {
        reply(requestId, { status: 'failed', message: 'credential payload is too short' });
        return;
      }
      const iv = bytes.slice(0, 12);
      const tag = bytes.slice(bytes.length - 16);
      const ciphertext = bytes.slice(12, bytes.length - 16);
      const properties: huks.HuksParam[] = [
        { tag: huks.HuksTag.HUKS_TAG_ALGORITHM, value: huks.HuksKeyAlg.HUKS_ALG_AES },
        { tag: huks.HuksTag.HUKS_TAG_KEY_SIZE, value: huks.HuksKeySize.HUKS_AES_KEY_SIZE_256 },
        { tag: huks.HuksTag.HUKS_TAG_PURPOSE, value: huks.HuksKeyPurpose.HUKS_KEY_PURPOSE_DECRYPT },
        { tag: huks.HuksTag.HUKS_TAG_PADDING, value: huks.HuksKeyPadding.HUKS_PADDING_NONE },
        { tag: huks.HuksTag.HUKS_TAG_BLOCK_MODE, value: huks.HuksCipherMode.HUKS_MODE_GCM },
        { tag: huks.HuksTag.HUKS_TAG_NONCE, value: iv },
        { tag: huks.HuksTag.HUKS_TAG_AE_TAG, value: tag },
      ];
      const options: huks.HuksOptions = { properties: properties, inData: ciphertext };
      const session = await huks.initSession(alias, options);
      const decrypted = await huks.finishSession(session.handle, options);
      reply(requestId, { status: 'ok', value: arrayToString(decrypted.outData as Uint8Array) });
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'credential cipher failed: %{public}s', describeError(error as Error));
      reply(requestId, { status: 'failed', message: describeError(error as Error) });
    }
  }

  private async ensureCredentialKey(alias: string): Promise<void> {
    const empty: huks.HuksOptions = { properties: [] };
    let exists = false;
    try {
      exists = await huks.isKeyItemExist(alias, empty);
    } catch (error) {
      const business = error as BusinessError;
      // 部分 HUKS 版本在 key 不存在时抛 12000011，而不是返回 false；这是首次登录的正常路径。
      if (business === undefined || business === null || business.code !== CODE_HUKS_KEY_NOT_EXIST) {
        throw new Error(describeError(error as Error));
      }
    }
    if (exists) {
      return;
    }
    const properties: huks.HuksParam[] = [
      { tag: huks.HuksTag.HUKS_TAG_ALGORITHM, value: huks.HuksKeyAlg.HUKS_ALG_AES },
      { tag: huks.HuksTag.HUKS_TAG_KEY_SIZE, value: huks.HuksKeySize.HUKS_AES_KEY_SIZE_256 },
      {
        tag: huks.HuksTag.HUKS_TAG_PURPOSE,
        value: huks.HuksKeyPurpose.HUKS_KEY_PURPOSE_ENCRYPT | huks.HuksKeyPurpose.HUKS_KEY_PURPOSE_DECRYPT,
      },
    ];
    await huks.generateKeyItem(alias, { properties: properties });
  }

  private async doPick(requestId: number, kind: number, suffixes: string[]): Promise<void> {
    let uris: string[];
    try {
      uris = await this.select(kind, suffixes);
    } catch (error) {
      const business = error as BusinessError;
      if (business !== undefined && business !== null && business.code === CODE_USER_CANCELLED) {
        reply(requestId, { status: 'cancelled' });
        return;
      }
      hilog.error(DOMAIN, TAG, 'picker failed: %{public}s', describeError(error as Error));
      reply(requestId, { status: 'failed', message: describeError(error as Error) });
      return;
    }
    hilog.info(DOMAIN, TAG, 'picked %{public}d uri(s), kind=%{public}d', uris.length, kind);
    if (uris.length === 0) {
      reply(requestId, { status: 'cancelled' });
      return;
    }
    const persisted = await this.persist(uris);
    hilog.info(DOMAIN, TAG, 'grants persisted=%{public}s', `${persisted}`);
    reply(requestId, { status: 'selected', paths: uris });
  }

  private async select(kind: number, suffixes: string[]): Promise<string[]> {
    const options = new picker.DocumentSelectOptions();
    options.maxSelectNumber = kind === KIND_DIRECTORY ? 1 : MAX_SELECTION;
    if (kind === KIND_DIRECTORY) {
      options.selectMode = picker.DocumentSelectMode.FOLDER;
    } else {
      options.selectMode = picker.DocumentSelectMode.FILE;
      const audioFilter = suffixes.map((suffix: string) => `.${suffix}`).join(',');
      options.fileSuffixFilters = [`Audio|${audioFilter}`];
    }
    const documentPicker = new picker.DocumentViewPicker(this.context);
    return await documentPicker.select(options);
  }

  private async persist(uris: string[]): Promise<boolean> {
    if (uris.length === 0) {
      return true;
    }
    const policies = policiesOf(uris);
    try {
      await fileShare.persistPermission(policies);
      return true;
    } catch (error) {
      hilog.warn(DOMAIN, TAG, 'persistPermission failed: %{public}s', describeError(error as Error));
      // The picker may already have persisted this selection. Verify the actual persistent
      // grants instead of mistaking a duplicate persist failure for revoked access.
      try {
        const persisted = await fileShare.checkPersistentPermission(policies);
        return persisted.length === uris.length && persisted.every((granted: boolean) => granted);
      } catch (checkError) {
        hilog.error(DOMAIN, TAG, 'checkPersistentPermission failed: %{public}s', describeError(checkError as Error));
        return false;
      }
    }
  }

  private async activate(uris: string[]): Promise<string[]> {
    if (uris.length === 0) {
      return [];
    }
    const missing: string[] = [];
    try {
      await fileShare.activatePermission(policiesOf(uris));
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'activatePermission failed: %{public}s', describeError(error as Error));
      // A batch can contain a revoked grant. Activate each root separately so it cannot
      // prevent other saved roots from being restored. A temporary readable URI alone
      // does not prove its persisted grant was activated successfully.
      if (uris.length === 1) {
        missing.push(uris[0]);
      } else {
        for (const uri of uris) {
          try {
            await fileShare.activatePermission(policiesOf([uri]));
          } catch (rootError) {
            missing.push(uri);
            hilog.warn(DOMAIN, TAG, 'activate root failed: %{public}s', describeError(rootError as Error));
          }
        }
      }
    }
    for (const uri of uris) {
      if (missing.indexOf(uri) >= 0) {
        continue;
      }
      try {
        fileIo.statSync(uri);
      } catch (error) {
        missing.push(uri);
      }
    }
    hilog.info(DOMAIN, TAG, 'activated %{public}d uri(s), missing %{public}d', uris.length, missing.length);
    return missing;
  }

  /** 把文件/文件夹 URI 展开成音频文件列表；文件夹递归，读不出来的 URI 记进 failed。 */
  private expandInto(uris: string[], entries: Entry[], failed: string[], suffixes: string[]): void {
    const seen: Set<string> = new Set<string>();
    for (const uri of uris) {
      try {
        const info = fileIo.statSync(uri);
        if (info.isDirectory()) {
          this.expandFolder(uri, entries, seen, failed, suffixes);
        } else {
          this.addEntry(uri, entries, seen, failed);
        }
      } catch (error) {
        hilog.error(DOMAIN, TAG, 'expand failed for %{public}s: %{public}s', uri, describeError(error as Error));
        failed.push(uri);
      }
    }
  }

  private expandFolder(folderUri: string, entries: Entry[], seen: Set<string>, failed: string[], suffixes: string[]): void {
    const directoryUri = folderUri.endsWith('/') ? folderUri : `${folderUri}/`;
    const listOptions: ListFileOptions = { recursion: true };
    let names: string[] = [];
    let listed = false;
    const targets: string[] = [directoryUri];
    if (!folderUri.endsWith('/')) {
      targets.push(folderUri);
    }
    for (const target of targets) {
      try {
        names = fileIo.listFileSync(target, listOptions);
        listed = true;
        break;
      } catch (error) {
        hilog.warn(DOMAIN, TAG, 'list failed for %{public}s: %{public}s', target, describeError(error as Error));
      }
    }
    if (!listed) {
      try {
        // 云盘/第三方文件管理器 URI 的 authority 指向 provider，不能直接 list；FileUri.path 指向可供本进程读取的映射路径。
        const path = new fileUri.FileUri(folderUri).path;
        names = fileIo.listFileSync(path, listOptions);
        listed = true;
        hilog.info(DOMAIN, TAG, 'listed folder through FileUri path: %{public}s', path);
      } catch (error) {
        hilog.error(DOMAIN, TAG, 'list failed for %{public}s: %{public}s', folderUri, describeError(error as Error));
      }
    }
    if (!listed) {
      failed.push(folderUri);
      return;
    }
    const baseUri = directoryUri;
    for (const name of names) {
      const relative = name.startsWith('/') ? name.substring(1) : name;
      if (!isAudio(relative, suffixes)) {
        continue;
      }
      this.addEntry(`${baseUri}${relative}`, entries, seen, failed);
    }
  }

  private addEntry(uri: string, entries: Entry[], seen: Set<string>, failed: string[]): void {
    if (seen.has(uri)) {
      return;
    }
    seen.add(uri);
    try {
      const info = fileIo.statSync(uri);
      const entry: Entry = {
        uri: uri,
        name: sourceName(uri),
        size: info.size,
        mtime: info.mtime,
      };
      entries.push(entry);
    } catch (error) {
      hilog.error(DOMAIN, TAG, 'stat failed for %{public}s: %{public}s', uri, describeError(error as Error));
      failed.push(uri);
    }
  }
}

function stringToArray(str: string): Uint8Array {
  const encoder = new util.TextEncoder();
  return encoder.encodeInto(str);
}

function arrayToString(arr: Uint8Array): string {
  const decoder = util.TextDecoder.create('utf-8', { ignoreBOM: true });
  return decoder.decodeToString(arr, { stream: false });
}

function policiesOf(uris: string[]): fileShare.PolicyInfo[] {
  const policies: fileShare.PolicyInfo[] = [];
  for (const uri of uris) {
    const policy: fileShare.PolicyInfo = {
      uri: uri,
      operationMode: fileShare.OperationMode.READ_MODE,
    };
    policies.push(policy);
  }
  return policies;
}

function reply(requestId: number, payload: Reply): void {
  StarMediaPickResult(requestId, JSON.stringify(payload));
}

function describeError(error: Error): string {
  const business = error as BusinessError;
  if (business !== undefined && business !== null && business.message !== undefined && business.message !== '') {
    return `${business.code}: ${business.message}`;
  }
  return `${error}`;
}

function suffixOf(path: string): string {
  const name = path.substring(path.lastIndexOf('/') + 1);
  const dot = name.lastIndexOf('.');
  return dot > 0 ? name.substring(dot + 1).toLowerCase() : '';
}

function suffixesOf(request: Request): string[] {
  const supplied = request.suffixes;
  return supplied !== undefined && supplied.length > 0 ? supplied : FALLBACK_AUDIO_SUFFIXES;
}

function isAudio(path: string, suffixes: string[]): boolean {
  return suffixes.indexOf(suffixOf(path)) >= 0;
}

/** Picker 返回的 URI 里中文等字符是百分号转义，文件名要解码后才适合展示与后缀判断。 */
function decodeName(name: string): string {
  try {
    return decodeURIComponent(name);
  } catch (error) {
    return name;
  }
}

/**
 * 从 URI 直接取最后一段作为文件名。
 * 不用 fileUri.FileUri(uri).name：文件管理器等 provider 的 URI（file://<bundle>/...）拿不到带后缀的文件名。
 */
function sourceName(uri: string): string {
  const queryStart = uri.indexOf('?');
  const withoutQuery = queryStart >= 0 ? uri.substring(0, queryStart) : uri;
  const trimmed = withoutQuery.endsWith('/')
    ? withoutQuery.substring(0, withoutQuery.length - 1)
    : withoutQuery;
  const slash = trimmed.lastIndexOf('/');
  const segment = slash >= 0 ? trimmed.substring(slash + 1) : trimmed;
  return decodeName(segment);
}
