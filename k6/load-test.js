// k6 load test: many caregivers loading timelines while others race to log the same doses.
//
//   docker run --rm -i -v "$PWD/k6:/scripts" -e BASE_URL=http://host.docker.internal:8088 \
//     grafana/k6 run /scripts/load-test.js
//
// What it checks, besides speed:
//   - no server errors (5xx) under load
//   - double-dose protection under load: every dose ends up given exactly once, and each
//     medication's pill count drops by exactly one dose, however many people tapped.

import http from 'k6/http'
import { check } from 'k6'
import { Counter } from 'k6/metrics'
import exec from 'k6/execution'

const BASE = __ENV.BASE_URL || 'http://localhost:8080'
const CAREGIVERS = 20
const MEDICATIONS = 10
const PASSWORD = 'load-test-password'
const START_PILLS = 30

const given = new Counter('doses_given')        // 200 from /administer
const alreadyGiven = new Counter('doses_409')   // "Already given by ..."

// 409 is an expected answer here (that's the double-dose protection), not a failure.
http.setResponseCallback(http.expectedStatuses(200, 201, 409))

export const options = {
  scenarios: {
    timeline_readers: { executor: 'constant-vus', vus: 40, duration: '60s', exec: 'readTimeline' },
    dose_loggers: { executor: 'constant-vus', vus: 20, duration: '60s', exec: 'logDose' },
  },
  thresholds: {
    http_req_failed: ['rate<0.001'],                                   // no unexpected errors
    'http_req_duration{scenario:timeline_readers}': ['p(95)<250'],
    'http_req_duration{scenario:dose_loggers}': ['p(95)<400'],
    checks: ['rate>0.999'],
  },
}

const json = (body, token) => ({
  headers: Object.assign({ 'Content-Type': 'application/json' }, token ? { Authorization: `Bearer ${token}` } : {}),
})

function register(name) {
  const email = `load-${name}-${Date.now()}-${Math.floor(Math.random() * 1e9)}@example.com`
  const res = http.post(`${BASE}/api/auth/register`, JSON.stringify({ name, email, password: PASSWORD }), json())
  return res.json()
}

/** "HH:mm" in UTC, a few minutes from now (the test circle uses the UTC zone). */
function utcSoon(minutes) {
  const d = new Date(Date.now() + minutes * 60_000)
  return { time: d.toISOString().slice(11, 16), date: d.toISOString().slice(0, 10) }
}

// Runs once: a circle with 20 caregivers and 10 medications, each with one dose due soon.
export function setup() {
  const admin = register('Admin')
  const token = admin.accessToken
  const circle = http.post(`${BASE}/api/circles`,
    JSON.stringify({ recipientName: 'Load Test Grandma', recipientTimezone: 'UTC' }), json(null, token)).json()

  const tokens = [token]
  for (let i = 0; i < CAREGIVERS; i++) {
    const user = register(`Caregiver${i}`)
    const invite = http.post(`${BASE}/api/circles/${circle.id}/invites`,
      JSON.stringify({ email: user.user.email, role: 'CAREGIVER' }), json(null, token)).json()
    const inviteToken = invite.inviteUrl.split('/').pop()
    http.post(`${BASE}/api/invites/${inviteToken}/accept`, null, json(null, user.accessToken))
    tokens.push(user.accessToken)
  }

  const soon = utcSoon(5)
  const medicationIds = []
  for (let m = 0; m < MEDICATIONS; m++) {
    const med = http.post(`${BASE}/api/circles/${circle.id}/medications`, JSON.stringify({
      name: `Loadamine ${m}`, dosage: '10 mg', instructions: '', pillsRemaining: START_PILLS, pillsPerDose: 1,
    }), json(null, token)).json()
    http.post(`${BASE}/api/medications/${med.id}/schedules`, JSON.stringify({
      timesOfDay: [soon.time], daysOfWeek: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'],
      assignedUserId: null,
    }), json(null, token))
    medicationIds.push(med.id)
  }
  const timeline = http.get(`${BASE}/api/circles/${circle.id}/timeline?date=${soon.date}`, json(null, token)).json()
  const doseIds = timeline.items.filter((item) => item.localTime === soon.time).map((item) => item.doseId)
  return { circleId: circle.id, tokens, doseIds, date: soon.date, adminToken: token, medicationIds }
}

const pick = (list) => list[Math.floor(Math.random() * list.length)]

export function readTimeline(data) {
  const res = http.get(`${BASE}/api/circles/${data.circleId}/timeline?date=${data.date}`, json(null, pick(data.tokens)))
  check(res, { 'timeline 200': (r) => r.status === 200 })
}

export function logDose(data) {
  const key = `${exec.vu.idInTest}-${exec.vu.iterationInScenario}`
  const res = http.post(`${BASE}/api/doses/${pick(data.doseIds)}/administer`, null, {
    headers: { Authorization: `Bearer ${pick(data.tokens)}`, 'Idempotency-Key': key },
  })
  check(res, { 'administer 200 or 409': (r) => r.status === 200 || r.status === 409 })
  if (res.status === 200) given.add(1)
  if (res.status === 409) alreadyGiven.add(1)
}

// Runs once at the end: the double-dose check.
export function teardown(data) {
  const meds = http.get(`${BASE}/api/circles/${data.circleId}/medications`, json(null, data.adminToken)).json()
  const timeline = http.get(`${BASE}/api/circles/${data.circleId}/timeline?date=${data.date}`,
    json(null, data.adminToken)).json()
  const givenCount = timeline.items.filter((i) => data.doseIds.includes(i.doseId) && i.status === 'GIVEN').length
  check(meds, {
    'every pill count dropped by exactly one dose': (list) => list.every((m) => m.pillsRemaining === START_PILLS - 1),
  })
  check(givenCount, { [`all ${data.doseIds.length} doses given exactly once`]: (n) => n === data.doseIds.length })
  console.log(`doses: ${data.doseIds.length}, given: ${givenCount}, pill counts: ${meds.map((m) => m.pillsRemaining).join(',')}`)
}
