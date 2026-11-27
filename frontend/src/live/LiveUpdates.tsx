import { Client } from '@stomp/stompjs'
import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { freshAccessToken } from '../api/client'
import { medicationKeys } from '../api/medications'
import type { LiveEvent } from '../api/types'

type ConnectionStatus = 'connecting' | 'live' | 'offline'

/** ws://localhost:5173/ws in development (Vite forwards it to the API), wss://... in production. */
function websocketUrl() {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}/ws`
}

/** "Omar marked Fictionalol as given", or null for changes that need no announcement. */
function describe(event: LiveEvent): string | null {
  const who = event.actor?.name ?? 'Someone'
  switch (event.type) {
    case 'DOSE_GIVEN':
      return `${who} marked ${event.medicationName} as given`
    case 'DOSE_SKIPPED':
      return `${who} skipped ${event.medicationName}`
    case 'NOTE_ADDED':
      return `${who} added a note`
    default:
      return null
  }
}

/**
 * Keeps this browser tab's timeline in sync with everyone else's.
 *
 * Opens one STOMP-over-WebSocket connection, subscribes to /topic/circles/{id}, and on every
 * event asks TanStack Query to re-fetch the timeline and medications. The event is only a
 * nudge; the data always comes from the REST API.
 *
 * Also shows a small "Live" indicator and a short notice when someone else gives or skips a dose.
 */
export function LiveUpdates({ circleId, myUserId }: { circleId: number; myUserId: number }) {
  const queryClient = useQueryClient()
  const [status, setStatus] = useState<ConnectionStatus>('connecting')
  const [notice, setNotice] = useState<string | null>(null)

  useEffect(() => {
    function refetchCircleData() {
      queryClient.invalidateQueries({ queryKey: medicationKeys.timelineAll(circleId) })
      queryClient.invalidateQueries({ queryKey: medicationKeys.list(circleId) })
    }

    const client = new Client({
      brokerURL: websocketUrl(),
      reconnectDelay: 3_000, // after a dropped connection, try again every 3 seconds
      // Runs before every (re)connect: the token is sent once, in the CONNECT frame, so make
      // sure it's not about to expire (it lasts 15 minutes; a connection can last hours).
      beforeConnect: async () => {
        const token = await freshAccessToken()
        client.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {}
      },
      onConnect: () => {
        setStatus('live')
        client.subscribe(`/topic/circles/${circleId}`, (message) => {
          const event = JSON.parse(message.body) as LiveEvent
          refetchCircleData()
          // No notice for my own actions: I already see the result on my screen.
          if (event.actor?.userId !== myUserId) {
            setNotice(describe(event))
          }
        })
        // Anything that happened while we were disconnected was missed: catch up now.
        refetchCircleData()
      },
      onWebSocketClose: () => setStatus('offline'),
      onStompError: () => setStatus('offline'),
    })

    client.activate()
    // Runs when the circle changes or the user logs out: close this connection.
    return () => {
      void client.deactivate()
    }
  }, [circleId, myUserId, queryClient])

  // Hide the notice after a few seconds.
  useEffect(() => {
    if (!notice) return
    const timer = setTimeout(() => setNotice(null), 6_000)
    return () => clearTimeout(timer)
  }, [notice])

  return (
    <>
      <p className={`live-status live-status--${status}`} title="Updates from other caregivers appear automatically">
        <span className="live-status__dot" aria-hidden="true" />
        {status === 'live' ? 'Live' : status === 'connecting' ? 'Connecting…' : 'Reconnecting…'}
      </p>
      {/* role="status": screen readers announce the notice without interrupting. */}
      <div className="live-notice" role="status" aria-live="polite">
        {notice && <p className="live-notice__text">{notice}</p>}
      </div>
    </>
  )
}
