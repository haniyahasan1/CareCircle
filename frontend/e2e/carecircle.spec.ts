import { expect, test, type APIRequestContext, type Page } from '@playwright/test'

/*
 * The main path through CareCircle in a real browser: log in, view the timeline, mark a dose
 * as given, watch a second window update live, and print the report.
 *
 * Each test creates its own fictional user, circle and medication through the API, with a
 * dose due a couple of minutes from now (so "Mark as given" is available).
 */

const PASSWORD = 'correct-horse-battery'
const ZONE = 'America/Toronto'
const EVERY_DAY = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

/** "HH:mm" in the care recipient's zone, a few minutes from now. */
function localTimeSoon(minutesAhead: number): string {
  return new Intl.DateTimeFormat('en-GB', { timeZone: ZONE, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
    .format(new Date(Date.now() + minutesAhead * 60_000))
}

async function circleWithADoseDueSoon(request: APIRequestContext) {
  const email = `e2e-${Date.now()}-${Math.random().toString(36).slice(2, 8)}@example.com`
  const registered = await request.post('/api/auth/register', { data: { name: 'Sara Example', email, password: PASSWORD } })
  expect(registered.ok()).toBeTruthy()
  const headers = { Authorization: `Bearer ${(await registered.json()).accessToken}` }

  const circle = await (await request.post('/api/circles', {
    headers, data: { recipientName: 'Grandma Rose', recipientTimezone: ZONE },
  })).json()
  const medication = await (await request.post(`/api/circles/${circle.id}/medications`, {
    headers, data: { name: 'Fictionalol', dosage: '10 mg', instructions: 'With breakfast', pillsRemaining: 30, pillsPerDose: 1 },
  })).json()
  const schedule = await request.post(`/api/medications/${medication.id}/schedules`, {
    headers, data: { timesOfDay: [localTimeSoon(2)], daysOfWeek: EVERY_DAY, assignedUserId: null },
  })
  expect(schedule.ok()).toBeTruthy()
  return { email }
}

async function logIn(page: Page, email: string) {
  await page.goto('/login')
  await page.getByLabel('Email').fill(email)
  await page.getByLabel('Password').fill(PASSWORD)
  await page.getByRole('button', { name: 'Log in', exact: true }).click()
  await expect(page.getByRole('heading', { level: 1, name: 'Today' })).toBeVisible()
}

test('log in, view the timeline and mark a dose as given', async ({ page, request }) => {
  const { email } = await circleWithADoseDueSoon(request)

  await logIn(page, email)
  const dose = page.getByRole('list', { name: 'Doses' }).getByRole('listitem').first()
  await expect(dose).toContainText('Fictionalol')
  await expect(dose).toContainText('Due now')

  await dose.getByRole('button', { name: 'Mark as given' }).click()

  await expect(dose).toContainText('Given by Sara Example at')
  await expect(dose.getByRole('button', { name: 'Mark as given' })).toHaveCount(0)
})

test('a second window updates live when a dose is given', async ({ browser, request }) => {
  const { email } = await circleWithADoseDueSoon(request)
  const first = await (await browser.newContext()).newPage()
  const second = await (await browser.newContext()).newPage()
  await logIn(first, email)
  await logIn(second, email)
  await expect(second.getByText('Live', { exact: true })).toBeVisible()

  await first.getByRole('button', { name: 'Mark as given' }).click()

  // No reload: the WebSocket event makes the second window re-fetch.
  await expect(second.getByRole('list', { name: 'Doses' })).toContainText('Given by Sara Example', { timeout: 3_000 })
})

test('the report prints without the app around it', async ({ page, request }) => {
  const { email } = await circleWithADoseDueSoon(request)
  await logIn(page, email)
  await page.getByRole('button', { name: 'Mark as given' }).click()
  await expect(page.getByText(/Given by Sara Example/)).toBeVisible()

  await page.getByRole('link', { name: 'Report' }).click()
  const sheet = page.getByRole('article', { name: 'Adherence report' })
  await expect(sheet.getByRole('row', { name: /Fictionalol/ })).toContainText('100%')

  // What the printer sees: the report only.
  await page.emulateMedia({ media: 'print' })
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeHidden()
  await expect(page.getByRole('button', { name: 'Print' })).toBeHidden()
  await expect(sheet).toBeVisible()

  const pdf = await page.pdf({ path: 'e2e-results/report.pdf', format: 'Letter', printBackground: true })
  expect(pdf.byteLength).toBeGreaterThan(1_000)
})
