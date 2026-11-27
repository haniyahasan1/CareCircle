import { useState, type FormEvent } from 'react'
import { Link, Navigate, useNavigate, useSearchParams } from 'react-router'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthContext'
import { safeNextPath } from '../auth/safeNextPath'
import { ErrorMessage, FormField } from '../components/FormField'

export function SignUpPage() {
  const { signUp, status } = useAuth()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const next = safeNextPath(searchParams.get('next'))

  const [form, setForm] = useState({
    name: '',
    email: searchParams.get('email') ?? '', // pre-filled when coming from an invite
    password: '',
    phone: '',
  })
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [submitting, setSubmitting] = useState(false)

  if (status === 'authenticated') return <Navigate to={next} replace />

  function update(field: keyof typeof form) {
    return (event: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [field]: event.target.value })
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setFieldErrors({})
    setSubmitting(true)
    try {
      await signUp(form)
      navigate(next, { replace: true })
    } catch (e) {
      if (e instanceof ApiError) {
        setFieldErrors(e.fieldErrors)
        setError(e.message)
      } else {
        setError('Could not reach the server. Please try again.')
      }
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="narrow">
      <h1>Create your account</h1>
      <form onSubmit={handleSubmit} noValidate>
        <ErrorMessage message={error} />
        <FormField
          label="Full Name"
          autoComplete="name"
          value={form.name}
          onChange={update('name')}
          error={fieldErrors.name}
          required
        />
        <FormField
          label="Email"
          type="email"
          autoComplete="email"
          value={form.email}
          onChange={update('email')}
          error={fieldErrors.email}
          required
        />
        <FormField
          label="Password"
          type="password"
          autoComplete="new-password"
          hint="At least 8 characters"
          value={form.password}
          onChange={update('password')}
          error={fieldErrors.password}
          required
        />
        <FormField
          label="Mobile number (optional)"
          type="tel"
          autoComplete="tel"
          hint="For text alerts about missed doses. International format, e.g. +14165550123"
          value={form.phone}
          onChange={update('phone')}
          error={fieldErrors.phone}
        />
        <button type="submit" className="button button--primary button--block" disabled={submitting}>
          {submitting ? 'Creating account…' : 'Create account'}
        </button>
      </form>
      <p>
        Already have an account? <Link to={`/login?next=${encodeURIComponent(next)}`}>Log in</Link>
      </p>
    </section>
  )
}
