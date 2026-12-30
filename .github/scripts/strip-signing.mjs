// CI 暂时不签名：去掉 build-profile.json5 中指向开发者本机的签名配置。
// build-profile.json5 是 JSON5（允许尾随逗号），这里只做最小处理。
import { readFileSync, writeFileSync } from 'node:fs'

const file = process.argv[2]
if (!file) throw new Error('usage: strip-signing.mjs <build-profile.json5>')
const data = JSON.parse(readFileSync(file, 'utf8').replace(/,(\s*[}\]])/g, '$1'))
if (data.app) {
  delete data.app.signingConfigs
  for (const product of data.app.products ?? []) delete product.signingConfig
}
writeFileSync(file, JSON.stringify(data, null, 2) + '\n')
console.log(`Stripped signing configuration from ${file}`)
