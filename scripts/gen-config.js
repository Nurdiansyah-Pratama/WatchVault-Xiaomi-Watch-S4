const fs = require('fs')
const path = require('path')

const rootDir = path.resolve(__dirname, '..')
const envPath = path.join(rootDir, '.env')
const watchOut = path.join(rootDir, 'watch-app', 'src', 'config.js')
const androidOut = path.join(rootDir, 'android-app', 'src', 'com', 'watchvault', 'app', 'VaultConfig.java')

function parseEnv(content) {
  const result = {}
  for (const rawLine of content.split(/\r?\n/)) {
    const line = rawLine.trim()
    if (!line || line.startsWith('#')) continue
    const idx = line.indexOf('=')
    if (idx === -1) continue
    const key = line.slice(0, idx).trim()
    let val = line.slice(idx + 1).trim()
    if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
      val = val.slice(1, -1)
    }
    result[key] = val
  }
  return result
}

if (!fs.existsSync(envPath)) {
  console.error('\n[ERROR] File .env tidak ditemukan! Salin .env.example menjadi .env lalu isi VAULT_TOPIC.\n')
  process.exit(1)
}

const env = parseEnv(fs.readFileSync(envPath, 'utf8'))
const vaultTopic = env.VAULT_TOPIC || ''
const port = parseInt(env.VAULT_PORT || '18766', 10) || 18766

if (!vaultTopic || vaultTopic.startsWith('ganti_dengan_')) {
  console.error('\n[ERROR] VAULT_TOPIC di .env masih placeholder!\n')
  process.exit(1)
}

fs.mkdirSync(path.dirname(watchOut), { recursive: true })
fs.mkdirSync(path.dirname(androidOut), { recursive: true })

const watchJs = `// AUTO-GENERATED dari .env oleh scripts/gen-config.js — JANGAN di-commit!
export const RELAY_URL = ${JSON.stringify('https://textdb.dev/api/data/' + vaultTopic)}
export const LOCAL_PORT = ${port}
`

const androidJava = `package com.watchvault.app;

// AUTO-GENERATED dari .env oleh scripts/gen-config.js — JANGAN di-commit!
public final class VaultConfig {
    public static final String VAULT_TOPIC = ${JSON.stringify(vaultTopic)};
    public static final String RELAY_URL = ${JSON.stringify('https://textdb.dev/api/data/' + vaultTopic)};
    public static final String CLOUD_UPLOAD_URL = "https://litterbox.catbox.moe/resources/internals/api.php";
    public static final int PORT = ${port};
}
`

fs.writeFileSync(watchOut, watchJs, 'utf8')
fs.writeFileSync(androidOut, androidJava, 'utf8')
console.log('[gen-config] watch-app/src/config.js & VaultConfig.java berhasil dibuat dari .env')
