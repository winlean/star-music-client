import { HvigorNode, HvigorPlugin, hvigor } from '@ohos/hvigor';
import { OhosHapContext, OhosPluginId } from '@ohos/hvigor-ohos-plugin';
import { spawn } from 'child_process';
import { existsSync, mkdirSync } from 'fs';
import { homedir } from 'os';
import { delimiter, dirname, join, resolve } from 'path';
import { resolveAppVersion } from './app-version';

/**
 * DevEco 的 Run/assembleHap 原本不会构建 Kotlin/Native，而是直接打包 entry/libs。
 * Always invoke the Gradle publication task before Hvigor reads the native library, headers or resources.
 */
function isSync(): boolean {
    const runtime = hvigor as unknown as { isSyncInternal?: () => boolean };
    return runtime.isSyncInternal?.() === true;
}

export const kotlinNativePublish: HvigorPlugin = {
    pluginId: 'star-music.kotlin-native-publish',
    apply(node: HvigorNode): void {
        // 同步项目只需要生成工程模型，不运行 Gradle 构建。真正的运行/安装/打包会重新进入这里。
        if (isSync()) return;
        node.afterNodeEvaluate(() => {
            const context = node.getContext(OhosPluginId.OHOS_HAP_PLUGIN) as OhosHapContext;
            const prerequisites = new Set<string>();
            // PreBuild is the first packaging task. The explicit additional dependencies also cover
            // direct native/resource build tasks, before their incremental inputs are inspected.
            context.targets(target => {
                const targetName = target.getTargetName();
                for (const suffix of ['PreBuild', 'ConfigureCmake', 'ProcessResource', 'CompileResource', 'ProcessLibs']) {
                    const taskName = `${targetName}@${suffix}`;
                    if (node.getTaskByName(taskName)) {
                        prerequisites.add(taskName);
                    }
                }
            });
            if (!prerequisites.has('default@PreBuild')) {
                throw new Error('Star Music: cannot attach Kotlin/Native publication to default@PreBuild. Refusing to package a possibly stale library.');
            }
            const repository = resolve(node.getNodePath(), '..', '..');
            node.registerTask({
                name: 'PublishKotlinNative',
                postDependencies: [...prerequisites],
                // Do not declare Hvigor incremental outputs: Gradle owns source/dependency tracking.
                // The task must run on every package build, including when Hvigor's own inputs are unchanged.
                run: () => publish(repository, context.getBuildMode()),
            });
        });
    },
};

async function publish(repository: string, mode: string): Promise<void> {
    if (mode !== 'debug' && mode !== 'release') {
        throw new Error(`Star Music: unsupported Kotlin/Native build mode: ${mode}`);
    }
    const variant = mode === 'debug' ? 'Debug' : 'Release';
    const task = `:publish${variant}BinariesToHarmonyApp`;
    const env = buildEnvironment(repository);
    const version = resolveAppVersion(repository);
    const args = [
        '-p', 'app-ohos',
        '-PharmonyAppPath=.',
        `-PappVersionName=${version.versionName}`,
        `-PappVersionCode=${version.versionCode}`,
        task,
        '--console=plain',
        '--no-daemon',
        '--no-watch-fs',
    ];
    if (env.STAR_MUSIC_OHOS_GRADLE_OFFLINE === '1') {
        args.push('--offline');
    }
    const windows = process.platform === 'win32';
    const command = windows ? (process.env.ComSpec || 'cmd.exe') : 'sh';
    // All arguments here are fixed; use a relative wrapper in its repository cwd so Windows paths
    // containing spaces do not require fragile cmd.exe quoting. No shell-interpolated user input.
    const commandArgs = windows ? ['/d', '/c', 'gradlew.bat', ...args] : ['./gradlew', ...args];
    const wrapper = join(repository, windows ? 'gradlew.bat' : 'gradlew');
    if (!existsSync(wrapper)) {
        throw new Error(`Star Music: Gradle wrapper not found at ${wrapper}`);
    }
    console.log(`[StarMusic] Building and publishing Kotlin/Native (${mode}) before HAP packaging.`);
    await new Promise<void>((complete, reject) => {
        const child = spawn(command, commandArgs, { cwd: repository, env, stdio: 'inherit' });
        child.once('error', reject);
        child.once('close', (code, signal) => {
            if (code === 0) {
                complete();
            } else {
                reject(new Error(`Star Music: ${task} failed (${signal || `exit ${code}`}); HAP packing was stopped to avoid using an old libkn.so.`));
            }
        });
    });
}

/** Equivalent to the essential build-env.sh defaults, including native Windows IDE launches. */
function buildEnvironment(repository: string): NodeJS.ProcessEnv {
    const env = { ...process.env };
    const windows = process.platform === 'win32';
    const pathKey = Object.keys(env).find(key => key.toUpperCase() === 'PATH') || 'PATH';
    const nodeDir = dirname(process.execPath);
    const inferredHomes = [resolve(nodeDir, '..', '..'), resolve(nodeDir, '..', '..', '..')];
    const defaultHome = windows
        ? join(process.env.ProgramFiles || 'C:\\Program Files', 'Huawei', 'DevEco Studio')
        : join(homedir(), '.local', 'opt', 'devecostudio');
    const isDevecoHome = (candidate: string): boolean =>
        existsSync(join(candidate, 'jbr')) || existsSync(join(candidate, 'tool', 'jre'));
    const devecoHome = process.env.DEVECO_HOME || [
        // The CLI and IDE may specify the SDK independently of the installation root.
        process.env.DEVECO_SDK_HOME && dirname(process.env.DEVECO_SDK_HOME),
        ...inferredHomes,
        defaultHome,
    ].find(candidate => candidate && isDevecoHome(candidate));
    if (devecoHome) {
        env.DEVECO_HOME = devecoHome;
    }
    if (!env.DEVECO_SDK_HOME && devecoHome) {
        env.DEVECO_SDK_HOME = join(devecoHome, 'sdk');
    }
    if (!env.OHOS_SDK_HOME && env.DEVECO_SDK_HOME) {
        env.OHOS_SDK_HOME = join(env.DEVECO_SDK_HOME, 'default', 'openharmony');
    }
    if (!env.JAVA_HOME && devecoHome) {
        const devecoJre = join(devecoHome, 'jbr');
        env.JAVA_HOME = existsSync(devecoJre) ? devecoJre : join(devecoHome, 'tool', 'jre');
    }
    if (!env.KONAN_DATA_DIR && existsSync(join(repository, '.konan'))) {
        env.KONAN_DATA_DIR = join(repository, '.konan');
    }
    if (!env.GRADLE_USER_HOME && existsSync(join(repository, '.gradle-home'))) {
        env.GRADLE_USER_HOME = join(repository, '.gradle-home');
    }
    const tools = [
        env.JAVA_HOME && join(env.JAVA_HOME, 'bin'),
        env.OHOS_SDK_HOME && join(env.OHOS_SDK_HOME, 'native', 'build-tools', 'cmake', 'bin'),
        env.OHOS_SDK_HOME && join(env.OHOS_SDK_HOME, 'toolchains'),
    ].filter((directory): directory is string => Boolean(directory) && existsSync(directory as string));
    env[pathKey] = [...tools, env[pathKey] || ''].join(delimiter);
    if (windows) {
        const temp = join(repository, 'build', 'ohos-tmp');
        mkdirSync(temp, { recursive: true });
        env.TEMP = env.TMP = env.TMPDIR = temp;
        const javaTemp = temp.replace(/\\/g, '/');
        env.JAVA_TOOL_OPTIONS = `${env.JAVA_TOOL_OPTIONS || ''} -Djava.io.tmpdir="${javaTemp}"`.trim();
    } else if (process.platform === 'linux' && env.OHOS_SDK_HOME) {
        const libraryPaths = [
            join(env.OHOS_SDK_HOME, 'previewer', 'common', 'bin'),
            env.DEVECO_SDK_HOME && join(env.DEVECO_SDK_HOME, 'default', 'hms', 'toolchains', 'lib'),
            join(homedir(), '.local', 'share', 'devecostudio', 'ld-libs'),
            join(homedir(), '.local', 'share', 'devecostudio', 'atomic-lib'),
        ].filter((directory): directory is string => Boolean(directory) && existsSync(directory as string));
        env.LD_LIBRARY_PATH = [...libraryPaths, env.LD_LIBRARY_PATH || ''].filter(Boolean).join(delimiter);
    }
    return env;
}
