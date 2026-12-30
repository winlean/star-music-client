import { readFileSync } from 'fs';
import { join } from 'path';

export interface AppVersion {
    readonly versionName: string;
    readonly versionCode: number;
}

const SEMVER_PATTERN = /^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-(alpha|beta|rc)(0[1-9]|[1-9][0-9]))?$/;
const SAFE_VERSION_NAME_PATTERN = /^[0-9A-Za-z._+-]+$/;
const OHOS_NUMERIC_VERSION_PATTERN = /^[0-9]+(\.[0-9]+){0,3}$/;

let cachedVersion: { repository: string; version: AppVersion } | undefined;

function normalizeReleaseVersion(raw: string): string {
    return raw.trim().replace(/^client-v/, '').replace(/^v/, '');
}

function readDefaultVersionName(repository: string): string {
    const file = join(repository, 'gradle', 'app-version.properties');
    const lines = readFileSync(file, 'utf8').split(/\r?\n/);
    for (const rawLine of lines) {
        const line = rawLine.trim();
        if (!line || line.startsWith('#')) continue;
        const eq = line.indexOf('=');
        if (eq > 0 && line.slice(0, eq).trim() === 'versionName') {
            const value = line.slice(eq + 1).trim();
            if (value) return value;
        }
    }
    throw new Error(`Star Music: missing versionName in ${file}`);
}

/**
 * 与 gradle/app-version.gradle.kts 保持一致，在同一次 Hvigor 构建内缓存结果，
 * 避免跨分钟边界导致 app.json5 与 BuildInfo.kt 的 versionCode 不一致。
 */
export function resolveAppVersion(repository: string): AppVersion {
    if (cachedVersion && cachedVersion.repository === repository) {
        return cachedVersion.version;
    }

    const envName = process.env.APP_VERSION_NAME?.trim();
    const envRelease = process.env.RELEASE_VERSION?.trim();
    const tag = process.env.GITHUB_REF_TYPE === 'tag' ? process.env.GITHUB_REF_NAME?.trim() : undefined;

    let versionName: string;
    if (envName) {
        versionName = envName;
    } else if (envRelease) {
        versionName = normalizeReleaseVersion(envRelease);
    } else if (tag && (tag.startsWith('client-v') || tag.startsWith('v')) && SEMVER_PATTERN.test(normalizeReleaseVersion(tag))) {
        versionName = normalizeReleaseVersion(tag);
    } else {
        versionName = readDefaultVersionName(repository);
    }

    if (!SAFE_VERSION_NAME_PATTERN.test(versionName)) {
        throw new Error(`Star Music: invalid app version name: ${versionName}`);
    }

    const envCode = process.env.APP_VERSION_CODE?.trim();
    let versionCode: number;
    if (envCode) {
        if (!/^[1-9][0-9]*$/.test(envCode)) {
            throw new Error(`Star Music: invalid APP_VERSION_CODE: ${envCode}`);
        }
        versionCode = Number(envCode);
        if (!Number.isSafeInteger(versionCode) || versionCode <= 0 || versionCode > 2_147_483_647) {
            throw new Error(`Star Music: APP_VERSION_CODE out of Int32 range: ${envCode}`);
        }
    } else {
        versionCode = Math.floor(Date.now() / 60_000);
    }

    const version: AppVersion = { versionName, versionCode };
    cachedVersion = { repository, version };
    return version;
}

/**
 * HarmonyOS app.json5 的 versionName 规范偏向纯数字点分格式；预发布后缀（如 -alpha01）仅保留数字部分，
 * 完整 versionName 仍通过 BuildInfo.kt 在应用「关于」页展示。
 */
export function formatOhosVersionName(versionName: string): string {
    if (OHOS_NUMERIC_VERSION_PATTERN.test(versionName)) {
        return versionName;
    }
    const numeric = versionName.split('-', 1)[0];
    if (OHOS_NUMERIC_VERSION_PATTERN.test(numeric)) {
        return numeric;
    }
    throw new Error(`Star Music: cannot convert versionName '${versionName}' to HarmonyOS numeric format`);
}
