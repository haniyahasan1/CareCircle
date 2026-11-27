import { useState } from 'react'
import { useReport } from '../api/records'
import type { ReportRow } from '../api/types'
import { useCurrentCircle } from '../circle/CircleContext'
import { ErrorMessage } from '../components/FormField'
import { addDays, formatDateTime, formatShortDate, todayIn } from '../format'

/**
 * A print-friendly adherence summary for a doctor's appointment. The screen version has date
 * pickers and a Print button; the printed page (see @media print in index.css) shows only the
 * report itself, in black on white.
 */
export function ReportPage() {
  const circle = useCurrentCircle()
  const today = todayIn(circle.recipientTimezone)
  const [from, setFrom] = useState(addDays(today, -29))
  const [to, setTo] = useState(today)
  const report = useReport(circle.id, from, to)

  return (
    <section className="report">
      <div className="no-print">
        <h1>Report</h1>
        <p className="lead">An adherence summary to print or save as PDF for a doctor's appointment.</p>
        <form className="filters" aria-label="Report period" onSubmit={(e) => e.preventDefault()}>
          <div className="field">
            <label htmlFor="report-from">From</label>
            <input id="report-from" type="date" value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
          </div>
          <div className="field">
            <label htmlFor="report-to">To</label>
            <input id="report-to" type="date" value={to} min={from} onChange={(e) => setTo(e.target.value)} />
          </div>
          <button type="button" className="button button--primary" onClick={() => window.print()}
            disabled={!report.data}>
            Print
          </button>
        </form>
      </div>

      <ErrorMessage message={report.error?.message} />
      {report.isPending && <p className="muted">Preparing the report…</p>}

      {report.data && (
        <article className="report-sheet" aria-label="Adherence report">
          <header>
            <h2>Medication adherence: {report.data.recipientName}</h2>
            <p>
              {formatShortDate(report.data.from)} to {formatShortDate(report.data.to)} · times in{' '}
              {report.data.timezone}
            </p>
            <p className="muted">
              "On time" means given within {report.data.lateAfterMinutes} minutes of the scheduled time.
              Generated {formatDateTime(report.data.generatedAt)}.
            </p>
          </header>

          {report.data.medications.length === 0 ? (
            <p>No doses were scheduled in this period.</p>
          ) : (
            <table className="data-table report-table">
              <thead>
                <tr>
                  <th scope="col">Medication</th>
                  <th scope="col">Scheduled</th>
                  <th scope="col">On time</th>
                  <th scope="col">Late</th>
                  <th scope="col">Skipped</th>
                  <th scope="col">Missed</th>
                  <th scope="col">% given</th>
                </tr>
              </thead>
              <tbody>
                {report.data.medications.map((row) => (
                  <Row key={row.medicationId} row={row} />
                ))}
              </tbody>
              <tfoot>
                <Row row={report.data.totals} />
              </tfoot>
            </table>
          )}
          <p className="report-sheet__footer">Portfolio project with fictional data. Not a medical device.</p>
        </article>
      )}
    </section>
  )
}

function Row({ row }: { row: ReportRow }) {
  return (
    <tr>
      <th scope="row">
        {row.name} {row.dosage && <span className="muted">{row.dosage}</span>}
      </th>
      <td>{row.scheduled}</td>
      <td>{row.givenOnTime}</td>
      <td>{row.givenLate}</td>
      <td>{row.skipped}</td>
      <td>{row.missed}</td>
      <td>{row.adherencePercent === null ? '–' : `${row.adherencePercent}%`}</td>
    </tr>
  )
}
