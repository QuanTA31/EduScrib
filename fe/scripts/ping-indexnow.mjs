// Tells IndexNow (Bing, Yandex, Seznam, Naver) that the pages listed in
// public/sitemap.xml changed. Bingbot crawls a small new domain on its own
// schedule — weeks — so without this ping Bing keeps serving a stale result
// long after Google has refreshed. The deploy workflow runs it; by hand:
// `npm run indexnow`, but only AFTER the new build is live, because the ping
// is rejected unless the search engine can fetch the key file from production.
// `npm run indexnow -- --dry-run` checks the key file and the sitemap locally
// and prints the payload without touching the network — the only safe way to
// test before the first deploy, since merely requesting a not-yet-deployed URL
// makes Cloudflare cache Caddy's index.html fallback for it (DEPLOY-KNOWLEDGE §10).
import { readdir, readFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const ENDPOINT = 'https://api.indexnow.org/indexnow'
const SITE = 'https://eduscrib.id.vn'
const publicDir = join(dirname(fileURLToPath(import.meta.url)), '..', 'public')

/** The key lives in public/<key>.txt, where the file name *is* the key. */
async function readKey() {
  const file = (await readdir(publicDir)).find((name) => /^[0-9a-f]{8,128}\.txt$/.test(name))
  if (!file) throw new Error(`Khong tim thay file khoa IndexNow (<key>.txt) trong ${publicDir}`)

  const key = file.slice(0, -'.txt'.length)
  const body = (await readFile(join(publicDir, file), 'utf8')).trim()
  if (body !== key) throw new Error(`${file} phai chua dung chuoi "${key}", dang chua "${body}"`)
  return key
}

/** Every URL the sitemap offers for indexing. */
async function readSitemapUrls() {
  const xml = await readFile(join(publicDir, 'sitemap.xml'), 'utf8')
  return [...xml.matchAll(/<loc>\s*([^\s<]+)\s*<\/loc>/g)].map(([, url]) => url)
}

/**
 * IndexNow accepts the ping only once it can fetch the key file itself, so a
 * Cloudflare entry still holding Caddy's index.html fallback breaks it silently
 * (docs/DEPLOY-KNOWLEDGE.md §10 — .txt is on Cloudflare's default cache list).
 * Check the bare URL, the one the search engine will ask for.
 */
async function verifyKeyFile(keyLocation, key) {
  const res = await fetch(keyLocation)
  const body = (await res.text()).trim()
  if (res.ok && body === key) return

  throw new Error(
    `${keyLocation} tra ve ${res.status} (${res.headers.get('content-type')}) thay vi khoa.\n` +
      'Neu body la index.html thi Cloudflare da cache ban SPA fallback: Caching -> Configuration ' +
      `-> Purge Cache -> Custom Purge -> URL -> ${keyLocation}`,
  )
}

async function main() {
  const dryRun = process.argv.includes('--dry-run')
  const key = await readKey()
  const keyLocation = `${SITE}/${key}.txt`
  const urlList = await readSitemapUrls()
  if (urlList.length === 0) throw new Error('sitemap.xml khong co <loc> nao')

  if (dryRun) {
    console.log(`[dry-run] keyLocation: ${keyLocation}`)
    console.log(`[dry-run] se gui ${urlList.length} URL:`)
    for (const url of urlList) console.log(`  ${url}`)
    return
  }

  await verifyKeyFile(keyLocation, key)

  const res = await fetch(ENDPOINT, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
    body: JSON.stringify({ host: new URL(SITE).host, key, keyLocation, urlList }),
  })

  // 200 = nhan, 202 = nhan nhung con dang xac minh khoa. Con lai la loi.
  if (res.status !== 200 && res.status !== 202) {
    throw new Error(`IndexNow tra ve ${res.status} ${res.statusText}: ${(await res.text()).slice(0, 500)}`)
  }

  console.log(`IndexNow ${res.status} — da gui ${urlList.length} URL:`)
  for (const url of urlList) console.log(`  ${url}`)
}

main().catch((error) => {
  console.error(`IndexNow that bai: ${error.message}`)
  process.exit(1)
})
