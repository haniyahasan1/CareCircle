/** Only allows relative paths, so ?next=https://evil.example can't redirect users off-site. */
export function safeNextPath(next: string | null): string {
  return next && next.startsWith('/') && !next.startsWith('//') ? next : '/'
}
