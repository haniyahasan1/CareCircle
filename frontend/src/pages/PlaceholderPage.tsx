type PlaceholderPageProps = {
  title: string
  description: string
  milestone: number
}

/** Stand-in for screens that are built in later milestones. */
export function PlaceholderPage({ title, description, milestone }: PlaceholderPageProps) {
  return (
    <section>
      <h1>{title}</h1>
      <p className="lead">{description}</p>
      <p className="muted">Coming in milestone {milestone}.</p>
    </section>
  )
}
