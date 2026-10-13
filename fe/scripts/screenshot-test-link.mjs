// Screenshots the public test flow (link + passcode + name, no account): entry → running → result.
// Usage: node scripts/screenshot-test-link.mjs <test link> <passcode>
import { chromium } from '@playwright/test'
import { mkdir } from 'node:fs/promises'

const [link, passcode] = process.argv.slice(2)
const VIEWPORTS = { desktop: { width: 1440, height: 900 }, mobile: { width: 390, height: 844 } }

await mkdir('screenshots', { recursive: true })
const browser = await chromium.launch()
for (const [label, viewport] of Object.entries(VIEWPORTS)) {
  const context = await browser.newContext({ viewport, isMobile: label === 'mobile', reducedMotion: 'reduce', locale: 'vi-VN' })
  const page = await context.newPage()
  page.on('dialog', (dialog) => dialog.accept())
  await page.goto(link, { waitUntil: 'networkidle' })
  await page.screenshot({ path: `screenshots/test-link-entry-${label}.png`, fullPage: true })
  await page.getByLabel('Mã làm bài').fill(passcode)
  await page.getByLabel('Họ và tên').fill(`Khách ${label}`)
  await page.getByRole('button', { name: 'Bắt đầu làm bài' }).click()
  await page.getByRole('timer').waitFor()
  // Answer the first question so the page shows a selected state
  await page.getByRole('radio').first().click()
  await page.waitForTimeout(800)
  await page.screenshot({ path: `screenshots/test-link-running-${label}.png`, fullPage: false })
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  if (overflow > 0) console.warn(`[${label}] horizontal overflow ${overflow}px`)
  await page.getByRole('button', { name: 'Nộp bài' }).first().click()
  await page.getByText('Đã nộp bài').waitFor()
  await page.waitForTimeout(500)
  await page.screenshot({ path: `screenshots/test-link-result-${label}.png`, fullPage: true })
  console.log(`saved ${label}`)
  await context.close()
}
await browser.close()
