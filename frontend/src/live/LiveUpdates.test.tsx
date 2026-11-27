import { act, screen, waitFor } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { LiveEvent, Timeline } from '../api/types'
import { FakeStompClient } from '../test/fakeStomp'
import { renderApp, sara } from '../test/renderApp'

const emptyDay: Timeline = { date: '2027-01-04', timezone: 'America/Toronto', items: [], notes: [] }

function event(overrides: Partial<LiveEvent>): LiveEvent {
  return {
    circleId: 10,
    type: 'DOSE_GIVEN',
    doseId: 42,
    medicationName: 'Fictionalol',
    actor: { userId: 2, name: 'Omar' },
    occurredAt: '2027-01-04T13:04:00Z',
    ...overrides,
  }
}

/** Renders Today, waits for the live connection, and returns the fake client and fetch mock. */
async function connected() {
  const { fetchMock } = renderApp('/', { 'GET /api/circles/10/timeline': emptyDay }, { loggedInAs: sara })
  expect(await screen.findByText('Live')).toBeInTheDocument()
  return { client: FakeStompClient.latest(), fetchMock }
}

function timelineRequests(fetchMock: Awaited<ReturnType<typeof connected>>['fetchMock']) {
  return fetchMock.mock.calls.filter(([input]) => String(input).startsWith('/api/circles/10/timeline')).length
}

describe('LiveUpdates', () => {
  it('connects with the access token and subscribes to the current circle', async () => {
    const { client } = await connected()

    expect(client.connectHeaders).toEqual({ Authorization: 'Bearer access-token' })
    expect([...client.subscriptions.keys()]).toEqual(['/topic/circles/10'])
  })

  it("re-fetches the timeline and announces another caregiver's dose", async () => {
    const { client, fetchMock } = await connected()
    await waitFor(() => expect(timelineRequests(fetchMock)).toBeGreaterThan(0))
    const before = timelineRequests(fetchMock)

    act(() => client.emit('/topic/circles/10', event({})))

    expect(await screen.findByText('Omar marked Fictionalol as given')).toBeInTheDocument()
    await waitFor(() => expect(timelineRequests(fetchMock)).toBeGreaterThan(before))
  })

  it('does not announce my own actions, but still re-fetches', async () => {
    const { client, fetchMock } = await connected()
    await waitFor(() => expect(timelineRequests(fetchMock)).toBeGreaterThan(0))
    const before = timelineRequests(fetchMock)

    act(() => client.emit('/topic/circles/10', event({ actor: { userId: sara.id, name: 'Sara' } })))

    await waitFor(() => expect(timelineRequests(fetchMock)).toBeGreaterThan(before))
    expect(screen.queryByText(/marked Fictionalol as given/)).not.toBeInTheDocument()
  })

  it('announces skips', async () => {
    const { client } = await connected()

    act(() => client.emit('/topic/circles/10', event({ type: 'DOSE_SKIPPED' })))

    expect(await screen.findByText('Omar skipped Fictionalol')).toBeInTheDocument()
  })
})
