// Logs in as a demo account and screenshots app screens at desktop and mobile sizes.
// Usage: node scripts/screenshot-app.mjs <identifier> <password> <route> [<route> ...]
// Example: node scripts/screenshot-app.mjs gv.ha@eduscrib.local Teacher@123 /app /app/classes
// A route may end with "@@Button text@@Tab text" to click controls (e.g. open a modal) before the capture.
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'

const [identifier, password, ...routes] = process.argv.slice(2)
const BASE = process.env.BASE_URL ?? 'http://localhost:5173'
const VIEWPORTS = {
  desktop: { width: 1440, height: 900 },
  mobile: { width: 390, height: 844 },
}

await mkdir('screenshots', { recursive: true })
const browser = await chromium.launch()

for (const [label, viewport] of Object.entries(VIEWPORTS)) {
  const context = await browser.newContext({ viewport, isMobile: label === 'mobile', hasTouch: label === 'mobile', reducedMotion: 'reduce', locale: 'vi-VN', timezoneId: 'Asia/Ho_Chi_Minh' })
  const page = await context.newPage()
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.locator('input[autocomplete="username"]').fill(identifier)
  await page.locator('input[autocomplete="current-password"]').fill(password)
  await page.locator('form button[type="submit"]').click()
  await page.waitForURL((url) => !url.pathname.startsWith('/login'))

  for (const spec of routes) {
    const [route, ...clicks] = spec.split('@@')
    await page.goto(`${BASE}${route}`, { waitUntil: 'networkidle' })
    // Scroll through so every whileInView block has revealed before capture
    await page.evaluate(async () => {
      const step = window.innerHeight / 2
      for (let y = 0; y < document.documentElement.scrollHeight; y += step) {
        window.scrollTo({ top: y, behavior: 'instant' })
        await new Promise((resolve) => setTimeout(resolve, 100))
      }
      window.scrollTo({ top: 0, behavior: 'instant' })
    })
    await page.waitForTimeout(600)
    for (const click of clicks) {
      const [text, nth = '1'] = click.split('#') // "Điều chỉnh#5" = fifth matching control
      const dialog = page.getByRole('dialog')
      const scope = (await dialog.count()) > 0 ? dialog : page // once a modal is open, click inside it
      const control = scope.getByRole('tab', { name: text }).or(scope.getByRole('button', { name: text, exact: true }))
      // Fallback for clickable table rows / cards: the visible text itself
      const visibleControl = control.filter({ visible: true })
      const target = (await visibleControl.count()) > 0 ? visibleControl : scope.getByText(text, { exact: true }).filter({ visible: true })
      await target.nth(Number(nth) - 1).click()
      await page.waitForTimeout(700)
    }
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    if (overflow > 0) {
      const culprits = await page.evaluate(() =>
        [...document.querySelectorAll('body *')]
          .filter((el) => el.getBoundingClientRect().right > window.innerWidth + 1)
          .slice(0, 5)
          .map((el) => `${el.tagName.toLowerCase()}.${String(el.className).slice(0, 80)}`),
      )
      console.warn(`[${label}] ${route}: horizontal overflow ${overflow}px`, culprits)
    }
    const name = [route.replace(/^\//, '').replace(/[/?=&]/g, '-') || 'home', ...clicks.map((c) => c.replace(/\W+/g, '').slice(0, 12) || 'click')].join('-')
    const path = `screenshots/${name}-${label}.png`
    await page.screenshot({ path, fullPage: clicks.length === 0 })
    console.log(`saved ${path}`)
  }
  await context.close()
}

await browser.close()
