import { useQuery } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react'
import { circleKeys, fetchMyCircles } from '../api/circles'
import type { Circle } from '../api/types'
import { useAuth } from '../auth/AuthContext'

/**
 * Which care circle the user is currently looking at. Most people belong to one circle,
 * but a home care worker might help several families, so the header offers a switcher.
 * The choice is remembered in localStorage.
 */
type CircleContextValue = {
  circles: Circle[]
  current: Circle | null
  isLoading: boolean
  selectCircle: (circleId: number) => void
}

const SELECTED_CIRCLE_KEY = 'carecircle.selectedCircleId'

const CircleContext = createContext<CircleContextValue | null>(null)

export function CircleProvider({ children }: { children: ReactNode }) {
  const { status } = useAuth()
  const query = useQuery({
    queryKey: circleKeys.all,
    queryFn: fetchMyCircles,
    enabled: status === 'authenticated',
  })
  const [selectedId, setSelectedId] = useState<number | null>(() => {
    const stored = localStorage.getItem(SELECTED_CIRCLE_KEY)
    return stored ? Number(stored) : null
  })

  const selectCircle = useCallback((circleId: number) => {
    localStorage.setItem(SELECTED_CIRCLE_KEY, String(circleId))
    setSelectedId(circleId)
  }, [])

  const value = useMemo<CircleContextValue>(() => {
    const circles = query.data ?? []
    // Fall back to the first circle if the remembered one is gone (e.g. removed from it).
    const current = circles.find((c) => c.id === selectedId) ?? circles[0] ?? null
    return { circles, current, isLoading: status === 'authenticated' && query.isPending, selectCircle }
  }, [query.data, query.isPending, selectedId, selectCircle, status])

  return <CircleContext.Provider value={value}>{children}</CircleContext.Provider>
}

// The hook lives next to its provider on purpose (standard React context pattern).
// oxlint-disable-next-line react/only-export-components
export function useCircles(): CircleContextValue {
  const value = useContext(CircleContext)
  if (!value) throw new Error('useCircles must be used inside <CircleProvider>')
  return value
}

/** For pages that only render once a circle is chosen (see RequireCircle). */
// The hook lives next to its provider on purpose (standard React context pattern).
// oxlint-disable-next-line react/only-export-components
export function useCurrentCircle(): Circle {
  const { current } = useCircles()
  if (!current) throw new Error('useCurrentCircle used outside <RequireCircle>')
  return current
}
