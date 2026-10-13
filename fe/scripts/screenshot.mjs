// Full-page screenshots at desktop and mobile sizes for design review.
// Usage: node scripts/screenshot.mjs [url] [name]
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'

const url = process.argv[2] ?? 'http://localhost:5173/'
const name = process.argv[3] ?? 'landing'

const VIEWPORTS = {
  desktop: { width: 1440, height: 900 },
  mobile: { width: 390, height: 844 },
}

await mkdir('screenshots', { recursive: true })
const browser = await chromium.launch()

for (const [label, viewport] of Object.entries(VIEWPORTS)) {
  const page = await browser.newPage({ viewport, isMobile: label === 'mobile', hasTouch: label === 'mobile' })
  await page.goto(url, { waitUntil: 'networkidle' })
  await page.evaluate(() => document.fonts.ready)

  // Scroll through the page so every whileInView section has revealed before capture
  await page.evaluate(async () => {
    const step = window.innerHeight / 2
    for (let y = 0; y < document.documentElement.scrollHeight; y += step) {
      window.scrollTo({ top: y, behavior: 'instant' })
      await new Promise((resolve) => setTimeout(resolve, 120))
    }
    window.scrollTo({ top: 0, behavior: 'instant' })
  })
  await page.waitForTimeout(900)

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  if (overflow > 0) console.warn(`[${label}] horizontal overflow: ${overflow}px`)

  const path = `screenshots/${name}-${label}.png`
  await page.screenshot({ path, fullPage: true })
  console.log(`saved ${path}`)
  await page.close()
}

await browser.close()
