import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import {
  useChangeRole,
  useCreateInvite,
  useMembers,
  usePendingInvites,
  useRemoveMember,
  useReorderChain,
} from '../api/circles'
import type { Circle, Member, Role } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { useCurrentCircle } from '../circle/CircleContext'
import { ErrorMessage, FormField } from '../components/FormField'
import { ROLE_DESCRIPTIONS, ROLE_LABELS, formatDateTime } from '../format'

const ROLES: Role[] = ['ADMIN', 'CAREGIVER', 'VIEWER']

/** Members of the circle, their roles, the escalation order, and (for admins) invites. */
export function CaregiversPage() {
  const circle = useCurrentCircle()
  const isAdmin = circle.myRole === 'ADMIN'
  const members = useMembers(circle.id)

  return (
    <section>
      <h1>Caregivers</h1>
      <p className="lead">The people looking after {circle.recipientName}.</p>

      {members.isPending && <p className="muted">Loading members…</p>}
      <ErrorMessage message={members.error?.message} />
      {members.data && (
        <>
          <MemberList circle={circle} members={members.data} isAdmin={isAdmin} />
          <EscalationOrder circle={circle} members={members.data} isAdmin={isAdmin} />
        </>
      )}

      {isAdmin && <InviteSection circleId={circle.id} />}
    </section>
  )
}

function MemberList({ circle, members, isAdmin }: { circle: Circle; members: Member[]; isAdmin: boolean }) {
  const { user } = useAuth()
  const changeRole = useChangeRole(circle.id)
  const removeMember = useRemoveMember(circle.id)
  const error = changeRole.error ?? removeMember.error

  return (
    <div className="section">
      <h2>Members</h2>
      <ErrorMessage message={error?.message} />
      <ul className="card-list">
        {members.map((member) => (
          <li key={member.userId} className="card">
            <div className="card__main">
              <p className="card__title">
                {member.name}
                {member.userId === user?.id && <span className="muted"> (you)</span>}
              </p>
              <p className="muted">{member.email}</p>
            </div>
            {isAdmin ? (
              <div className="card__actions">
                <label className="visually-hidden" htmlFor={`role-${member.userId}`}>
                  Role for {member.name}
                </label>
                <select
                  id={`role-${member.userId}`}
                  value={member.role}
                  disabled={changeRole.isPending}
                  onChange={(e) => changeRole.mutate({ userId: member.userId, role: e.target.value as Role })}
                >
                  {ROLES.map((role) => (
                    <option key={role} value={role}>
                      {ROLE_LABELS[role]}
                    </option>
                  ))}
                </select>
                <button
                  className="button button--quiet"
                  disabled={removeMember.isPending}
                  onClick={() => {
                    if (window.confirm(`Remove ${member.name} from ${circle.recipientName}'s circle?`)) {
                      removeMember.mutate(member.userId)
                    }
                  }}
                >
                  Remove
                </button>
              </div>
            ) : (
              <span className="badge">{ROLE_LABELS[member.role]}</span>
            )}
          </li>
        ))}
      </ul>
    </div>
  )
}

/**
 * Who gets a text, in order, when a dose is missed (texts start in milestone 6).
 * Admins reorder with Move up / Move down; we send the complete new order to the server.
 */
function EscalationOrder({ circle, members, isAdmin }: { circle: Circle; members: Member[]; isAdmin: boolean }) {
  const reorder = useReorderChain(circle.id)
  const chain = members
    .filter((m) => m.escalationOrder !== null)
    .sort((a, b) => a.escalationOrder! - b.escalationOrder!)

  function move(index: number, direction: -1 | 1) {
    const ids = chain.map((m) => m.userId)
    const target = index + direction
    ;[ids[index], ids[target]] = [ids[target], ids[index]] // swap the two neighbours
    reorder.mutate(ids)
  }

  return (
    <div className="section">
      <h2>Missed-dose alert order</h2>
      <p className="muted">
        If a dose is missed, these people are contacted one after another until someone handles it. Viewers
        are not included.
      </p>
      <ErrorMessage message={reorder.error?.message} />
      <ol className="card-list">
        {chain.map((member, index) => (
          <li key={member.userId} className="card">
            <div className="card__main">
              <p className="card__title">
                {index + 1}. {member.name}
              </p>
              <p className="muted">{ROLE_LABELS[member.role]}</p>
            </div>
            {isAdmin && chain.length > 1 && (
              <div className="card__actions">
                <button
                  className="button"
                  disabled={index === 0 || reorder.isPending}
                  onClick={() => move(index, -1)}
                  aria-label={`Move ${member.name} up`}
                >
                  ↑ Up
                </button>
                <button
                  className="button"
                  disabled={index === chain.length - 1 || reorder.isPending}
                  onClick={() => move(index, 1)}
                  aria-label={`Move ${member.name} down`}
                >
                  ↓ Down
                </button>
              </div>
            )}
          </li>
        ))}
      </ol>
    </div>
  )
}

function InviteSection({ circleId }: { circleId: number }) {
  const createInvite = useCreateInvite(circleId)
  const pending = usePendingInvites(circleId, true)
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('CAREGIVER')
  const [copied, setCopied] = useState(false)

  const fieldErrors = createInvite.error instanceof ApiError ? createInvite.error.fieldErrors : {}

  function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setCopied(false)
    createInvite.mutate({ email, role }, { onSuccess: () => setEmail('') })
  }

  async function copyLink(url: string) {
    await navigator.clipboard.writeText(url)
    setCopied(true)
  }

  return (
    <div className="section">
      <h2>Invite someone</h2>
      <form onSubmit={handleSubmit} noValidate>
        <ErrorMessage message={createInvite.error?.message} />
        <FormField
          label="Their email"
          type="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          error={fieldErrors.email}
          required
        />
        <fieldset className="field">
          <legend>Role</legend>
          {ROLES.map((r) => (
            <label key={r} className="radio">
              <input type="radio" name="role" value={r} checked={role === r} onChange={() => setRole(r)} />
              <span>
                <strong>{ROLE_LABELS[r]}</strong> <span className="muted">{ROLE_DESCRIPTIONS[r]}</span>
              </span>
            </label>
          ))}
        </fieldset>
        <button type="submit" className="button button--primary" disabled={createInvite.isPending}>
          {createInvite.isPending ? 'Creating link…' : 'Create invite link'}
        </button>
      </form>

      {createInvite.data && (
        <div className="alert alert--success" role="status">
          <p>
            Invite link for <strong>{createInvite.data.email}</strong>. Send it to them by email or text. It works
            once and expires {formatDateTime(createInvite.data.expiresAt)}.
          </p>
          <input
            className="invite-link"
            readOnly
            value={createInvite.data.inviteUrl}
            aria-label="Invite link"
            onFocus={(e) => e.target.select()}
          />
          <button className="button" onClick={() => copyLink(createInvite.data!.inviteUrl)}>
            {copied ? 'Copied' : 'Copy link'}
          </button>
        </div>
      )}

      {pending.data && pending.data.length > 0 && (
        <>
          <h3>Waiting to join</h3>
          <ul className="card-list">
            {pending.data.map((invite) => (
              <li key={invite.id} className="card">
                <div className="card__main">
                  <p className="card__title">{invite.email}</p>
                  <p className="muted">
                    {ROLE_LABELS[invite.role]} · expires {formatDateTime(invite.expiresAt)}
                  </p>
                </div>
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  )
}
