import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { safeNextPath } from '../auth/safeNextPath'
import { ErrorMessage, FormField } from '../components/FormField'

export function LoginPage() {
  const { logIn, status } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const next = safeNextPath(searchParams.get('next'))

  const [email, setEmail] = useState(searchParams.get('email') ?? '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  if (status === 'authenticated') return <Navigate to={next} replace />

  async function handleSubmit(event: FormEvent) {
    event.preventDefault() // stop the browser's own full-page form submission
    setError(null)
    setSubmitting(true)
    try {
      await logIn(email, password)
      navigate(next, { replace: true })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not reach the server. Please try again.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="narrow">
      <h1>Log in</h1>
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
