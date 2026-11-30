import { expect, test } from '@playwright/test'

/*
 * README screenshots of the demo circle. Not a test: skipped unless SCREENSHOTS=1, and needs a
 * server with DEMO_ENABLED=true.
 *   SCREENSHOTS=1 E2E_BASE_URL=http://localhost:8088 npx playwright test screenshots
 */
test.skip(!process.env.SCREENSHOTS, 'Set SCREENSHOTS=1 to capture README screenshots')

const OUT = '../docs/screenshots'

test('capture screenshots of the demo', async ({ browser }) => {
  for (const [device, viewport] of [['phone', { width: 390, height: 844 }], ['desktop', { width: 1280, height: 900 }]] as const) {
    const page = await (await browser.newContext({ viewport, deviceScaleFactor: 2 })).newPage()
    await page.goto('/login')
    await page.getByRole('button', { name: 'Log in to the demo' }).click()
    await expect(page.getByRole('heading', { level: 1, name: 'Today' })).toBeVisible()
    await expect(page.getByText('Live', { exact: true })).toBeVisible()
    await page.screenshot({ path: `${OUT}/today-${device}.png`, fullPage: device === 'phone' })

    if (device === 'desktop') {
      for (const [path, name] of [['/medications', 'medications'], ['/history', 'history'], ['/report', 'report'],
        ['/caregivers', 'caregivers']] as const) {
        await page.goto(path)
        await page.waitForLoadState('networkidle')
        await page.screenshot({ path: `${OUT}/${name}.png` })
      }
    }
  }
})
