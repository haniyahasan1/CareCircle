import { Link, useNavigate, useParams } from 'react-router'
import { useAcceptInvite, useInvitePreview } from '../api/circles'
import { useAuth } from '../auth/AuthContext'
import { useCircles } from '../circle/CircleContext'
import { ErrorMessage } from '../components/FormField'
import { ROLE_DESCRIPTIONS, ROLE_LABELS, formatDateTime } from '../format'

/** Opened from an invite link: /invites/<token>. Works whether or not you're logged in. */
export function AcceptInvitePage() {
  const { token = '' } = useParams()
  const { status, user } = useAuth()
  const { selectCircle } = useCircles()
  const navigate = useNavigate()
  const preview = useInvitePreview(token)
  const accept = useAcceptInvite(token)

  if (preview.isPending) return <p className="muted">Loading invite…</p>
  if (preview.isError) {
    return (
      <section className="narrow">
        <h1>Invite not found</h1>
        <p className="lead">This invite link isn't valid. Check you copied the whole link, or ask for a new one.</p>
      </section>
    )
  }

  const invite = preview.data
  const here = `/invites/${token}`

  return (
    <section className="narrow">
      <h1>Join {invite.recipientName}'s care circle</h1>
      <p className="lead">
        {invite.invitedByName} invited <strong>{invite.email}</strong> to join as{' '}
        <strong>{ROLE_LABELS[invite.role]}</strong>.
      </p>
      <p className="muted">{ROLE_DESCRIPTIONS[invite.role]}.</p>

      {invite.status === 'ACCEPTED' && <p className="alert">This invite has already been used.</p>}
      {invite.status === 'EXPIRED' && (
        <p className="alert">This invite expired. Ask {invite.invitedByName} to send a new one.</p>
      )}

      {invite.status === 'PENDING' && status === 'anonymous' && (
        <>
          <p>Log in or create an account with {invite.email} to accept.</p>
          <div className="button-row">
            <Link
              className="button button--primary"
              to={`/signup?next=${encodeURIComponent(here)}&email=${encodeURIComponent(invite.email)}`}
            >
              Create account
            </Link>
            <Link
              className="button"
              to={`/login?next=${encodeURIComponent(here)}&email=${encodeURIComponent(invite.email)}`}
            >
              Log in
            </Link>
          </div>
        </>
      )}

      {invite.status === 'PENDING' && status === 'authenticated' && user && (
        <>
          {user.email !== invite.email && (
            <p className="alert">
              You're logged in as {user.email}, but this invite is for {invite.email}. Log out and log in with
              that email to accept it.
            </p>
          )}
          <ErrorMessage message={accept.error?.message} />
          <button
            className="button button--primary button--block"
            disabled={accept.isPending || user.email !== invite.email}
            onClick={() =>
              accept.mutate(undefined, {
                onSuccess: (circle) => {
                  selectCircle(circle.id)
                  navigate('/')
                },
              })
            }
          >
            {accept.isPending ? 'Joining…' : `Join ${invite.recipientName}'s circle`}
          </button>
          <p className="muted">Invite expires {formatDateTime(invite.expiresAt)}.</p>
        </>
      )}
    </section>
  )
}
