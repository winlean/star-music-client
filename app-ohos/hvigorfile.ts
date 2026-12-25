import { hvigor } from '@ohos/hvigor';
import { appTasks, OhosAppContext, OhosPluginId } from '@ohos/hvigor-ohos-plugin';
import { resolve } from 'path';
import { formatOhosVersionName, resolveAppVersion } from './hvigor/app-version';

const appVersion = resolveAppVersion(resolve(__dirname, '..'));

hvigor.nodesEvaluated(() => {
    const appContext = hvigor.getRootNode().getContext(OhosPluginId.OHOS_APP_PLUGIN) as OhosAppContext | undefined;
    if (!appContext) {
        return;
    }
    const appJson = appContext.getAppJsonOpt();
    const ohosVersionName = formatOhosVersionName(appVersion.versionName);
    if (appJson.app.versionName !== ohosVersionName || appJson.app.versionCode !== appVersion.versionCode) {
        appContext.setAppJsonOpt({
            ...appJson,
            app: {
                ...appJson.app,
                versionName: ohosVersionName,
                versionCode: appVersion.versionCode,
            },
        });
        console.log(`[StarMusic] Using unified app version: ${ohosVersionName} (${appVersion.versionCode}) [build: ${appVersion.versionName}]`);
    }
});

export default {
    system: appTasks,  /* Built-in plugin of Hvigor. It cannot be modified. */
    plugins: []        /* Custom plugin to extend the functionality of Hvigor. */
}
