// Renders public/favicon.svg into the raster icons Google Search and social
// previews require (Google does not support SVG favicons), plus the Open Graph
// card. Run after changing the logo: `node scripts/generate-icons.mjs`.
import { chromium } from '@playwright/test'
import { mkdir, readFile, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const publicDir = join(root, 'public')

// Google Search needs > 48x48; the 512 file doubles as the Organization logo.
const PNG_SIZES = [
  { size: 96, file: 'favicon-96.png' },
  { size: 180, file: 'apple-touch-icon.png' },
  { size: 192, file: 'icon-192.png' },
  { size: 512, file: 'icon-512.png' },
]
const ICO_SIZES = [16, 32, 48]

/** Renders the logo mark at `size` px on a transparent background. */
async function renderMark(page, svg, size) {
  await page.setViewportSize({ width: size, height: size })
  await page.setContent(
    `<html><body style="margin:0">
       <div style="width:${size}px;height:${size}px">${svg}</div>
     </body></html>`,
  )
  const mark = page.locator('svg')
  await mark.evaluate((el, px) => {
    el.setAttribute('width', px)
    el.setAttribute('height', px)
  }, size)
  return page.screenshot({ omitBackground: true })
}

/** Packs PNG buffers into a single multi-resolution .ico file. */
function buildIco(images) {
  const header = Buffer.alloc(6)
  header.writeUInt16LE(0, 0) // reserved
  header.writeUInt16LE(1, 2) // type: icon
  header.writeUInt16LE(images.length, 4)

  let offset = 6 + images.length * 16
  const entries = images.map(({ size, data }) => {
    const entry = Buffer.alloc(16)
    entry.writeUInt8(size >= 256 ? 0 : size, 0)
    entry.writeUInt8(size >= 256 ? 0 : size, 1)
    entry.writeUInt8(0, 2) // palette colours
    entry.writeUInt8(0, 3) // reserved
    entry.writeUInt16LE(1, 4) // colour planes
    entry.writeUInt16LE(32, 6) // bits per pixel
    entry.writeUInt32LE(data.length, 8)
    entry.writeUInt32LE(offset, 12)
    offset += data.length
    return entry
  })

  return Buffer.concat([header, ...entries, ...images.map((image) => image.data)])
}

/** Renders the 1200x630 Open Graph card used by Facebook, Zalo and LinkedIn. */
async function renderOgImage(page, svg) {
  await page.setViewportSize({ width: 1200, height: 630 })
  await page.setContent(
    `<html>
       <head>
         <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
         <link href="https://fonts.googleapis.com/css2?family=Plus+Jakarta+Sans:wght@500;800&display=swap" rel="stylesheet">
       </head>
       <body style="margin:0;width:1200px;height:630px;display:flex;flex-direction:column;
                    align-items:center;justify-content:center;gap:28px;
                    font-family:'Plus Jakarta Sans',system-ui,sans-serif;
                    background:radial-gradient(circle at 50% 38%, #3B1E7A 0%, #1E0A45 62%)">
         <div style="width:148px;height:148px">${svg}</div>
         <div style="font-size:84px;font-weight:800;color:#fff;letter-spacing:-.02em">EduScrib</div>
         <div style="font-size:34px;font-weight:500;color:#C4B5FD;text-align:center;max-width:860px;line-height:1.4">
           Nền tảng quản lý all-in-one cho giáo viên, gia sư tự do
         </div>
       </body>
     </html>`,
  )
  await page.evaluate(() => document.fonts.ready)
  return page.screenshot()
}

const svg = await readFile(join(publicDir, 'favicon.svg'), 'utf8')
const browser = await chromium.launch()
const page = await browser.newPage({ deviceScaleFactor: 1 })
await mkdir(publicDir, { recursive: true })

for (const { size, file } of PNG_SIZES) {
  await writeFile(join(publicDir, file), await renderMark(page, svg, size))
  console.log(`${file} (${size}x${size})`)
}

const icoImages = []
for (const size of ICO_SIZES) {
  icoImages.push({ size, data: await renderMark(page, svg, size) })
}
await writeFile(join(publicDir, 'favicon.ico'), buildIco(icoImages))
console.log(`favicon.ico (${ICO_SIZES.join(', ')})`)

await writeFile(join(publicDir, 'og-image.png'), await renderOgImage(page, svg))
console.log('og-image.png (1200x630)')

await browser.close()
