;(function (config) {
    const fs = require('fs');
    const assetName = 'sql-wasm-browser.wasm';
    const assetPath = require.resolve('sql.js/dist/' + assetName);

    config.plugins.push({
        apply(compiler) {
            const { Compilation, sources } = compiler.webpack;
            compiler.hooks.thisCompilation.tap('SqlJsWasm', (compilation) => {
                compilation.fileDependencies.add(assetPath);
                compilation.hooks.processAssets.tap({
                    name: 'SqlJsWasm',
                    stage: Compilation.PROCESS_ASSETS_STAGE_ADDITIONAL
                }, () => {
                    // sql.js fetches its WASM by this fixed filename rather than importing it.
                    compilation.emitAsset(assetName, new sources.RawSource(fs.readFileSync(assetPath)));
                });
            });
        }
    });
})(config);
