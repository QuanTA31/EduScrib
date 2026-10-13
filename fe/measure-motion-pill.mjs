import { chromium } from '@playwright/test'

const BASE = 'http://localhost:5173'

const browser = await chromium.launch()
const context = await browser.newContext({
  viewport: { width: 1440, height: 900 },
  locale: 'vi-VN',
  timezoneId: 'Asia/Ho_Chi_Minh',
})
const page = await context.newPage()

// Login
await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
await page.locator('input[autocomplete="username"]').fill('gv.ha@eduscrib.local')
await page.locator('input[autocomplete="current-password"]').fill('Teacher@123')
await page.locator('form button[type="submit"]').click()
await page.waitForURL((url) => !url.pathname.startsWith('/login'))

// Navigate to /app
await page.goto(`${BASE}/app`, { waitUntil: 'networkidle' })

// Scroll down to find "Xem chi tiết theo lớp" button
await page.evaluate(() => window.scrollTo({ top: document.documentElement.scrollHeight / 2, behavior: 'instant' }))
await page.waitForTimeout(300)

// Find and click "Xem chi tiết theo lớp"
const detailButton = page.getByRole('link', { name: 'Xem chi tiết theo lớp' }).first()
if (!(await detailButton.isVisible({ timeout: 1000 }))) {
  console.log('ERROR: "Xem chi tiết theo lớp" button not visible')
  await browser.close()
  process.exit(1)
}

// Measure pill position before click
const positionBefore = await page.evaluate(() => {
  const pill = document.querySelector('aside [aria-current="page"] span[class*="absolute"]')
  return pill?.getBoundingClientRect().top || null
})
console.log(`Pill position before click: ${positionBefore}px`)

// Click button
await detailButton.click()

// Measure pill position during animation (every 16ms for 600ms)
const positions = []
for (let i = 0; i < 600; i += 16) {
  const pos = await page.evaluate(() => {
    const pill = document.querySelector('aside [aria-current="page"] span[class*="absolute"]')
    return pill?.getBoundingClientRect().top || null
  })
  positions.push(pos)
  await page.waitForTimeout(16)
}

// Check if movement is monotonic (no jumping back)
let isMonotonic = true
for (let i = 1; i < positions.length; i++) {
  if (positions[i] !== null && positions[i - 1] !== null) {
    const delta = positions[i] - positions[i - 1]
    if (delta > 2) {
      // Jumping forward more than 2px (tolerance for rounding)
      isMonotonic = false
      break
    }
  }
}

console.log(`Pill positions during animation: ${positions.map(p => Math.round(p)).join(', ')}`)
console.log(`Is movement monotonic (no jumping back)? ${isMonotonic ? 'YES' : 'NO'}`)
console.log(`Pill position after click: ${positions[positions.length - 1]}px`)

await context.close()
await browser.close()
