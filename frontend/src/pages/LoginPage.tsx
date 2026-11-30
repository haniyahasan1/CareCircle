import { useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { ApiError, apiFetch } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { safeNextPath } from '../auth/safeNextPath'
import { ErrorMessage, FormField } from '../components/FormField'

type DemoInfo = { enabled: boolean; email: string | null; password: string | null }

export function LoginPage() {
  const { logIn, status } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const next = safeNextPath(searchParams.get('next'))

  const [email, setEmail] = useState(searchParams.get('email') ?? '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  // On the public demo site, the server shares a fictional demo account.
  const demo = useQuery({
    queryKey: ['demo'],
    queryFn: () => apiFetch<DemoInfo>('/api/demo', { auth: false }),
    retry: false,
  })

  if (status === 'authenticated') return <Navigate to={next} replace />

  async function submit(loginEmail: string, loginPassword: string) {
    setError(null)
    setSubmitting(true)
    try {
      await logIn(loginEmail, loginPassword)
      navigate(next, { replace: true })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not reach the server. Please try again.')
    } finally {
      setSubmitting(false)
    }
  }

  function handleSubmit(event: FormEvent) {
    event.preventDefault() // stop the browser's own full-page form submission
    void submit(email, password)
  }

  return (
    <section className="narrow">
      <h1>Log in</h1>
      {demo.data?.enabled && demo.data.email && demo.data.password && (
        <div className="alert alert--success">
          <p>
            <strong>Try the demo.</strong> Log in as Sara, an admin of a fictional care circle with a month of
            history. Everything in it is made up.
          </p>
          <button
            type="button"
            className="button button--primary"
            disabled={submitting}
            onClick={() => void submit(demo.data.email!, demo.data.password!)}
          >
            Log in to the demo
          </button>
        </div>
      )}
      <form onSubmit={handleSubmit} noValidate>
        <ErrorMessage message={error} />
        <FormField
          label="Email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          required
        />
        <FormField
          label="Password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
        <button type="submit" className="button button--primary button--block" disabled={submitting}>
          {submitting ? 'Logging in…' : 'Log in'}
        </button>
      </form>
      <p>
        New to CareCircle? <Link to={`/signup?next=${encodeURIComponent(next)}`}>Create an account</Link>
      </p>
    </section>
  )
}
