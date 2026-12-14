import React, { useEffect, useState } from 'react'
import {
  ArrowUpFromLine,
  FileSpreadsheet,
  Layers,
  RefreshCw,
  Store,
  PackageOpen,
  CheckCircle2,
} from 'lucide-react'
import Report from './Report.jsx'
import exampleCsv from '../../examples/mixed.csv?raw'

async function request(url, options) {
  const response = await fetch(url, options)
  if (!response.ok) {
    const problem = await response.json().catch(() => null)
    throw new Error(problem?.detail || 'Request failed (' + response.status + '). Please try again.')
  }
  return response.json()
}

function Receipt({ result }) {
  if (!result) return null
  return (
    <div className="receipt">
      <CheckCircle2 size={18} aria-hidden="true" />
      <div>
        <strong>{result.inserted} new</strong> · {result.duplicates}{' '}
        {result.duplicates === 1 ? 'duplicate' : 'duplicates'} · {result.rejected} rejected
        {result.pages > 0 && (
          <span>
            {' '}
            · {result.pages} pages · {result.retries} {result.retries === 1 ? 'retry' : 'retries'}
          </span>
        )}
        {result.issues.length > 0 && (
          <details>
            <summary>Review rejected rows</summary>
            <ul>
              {result.issues.map((issue) => (
                <li key={issue.line}>
                  Line {issue.line} · {issue.code}
                </li>
              ))}
            </ul>
          </details>
        )}
      </div>
    </div>
  )
}

export default function App() {
  const [seller, setSeller] = useState('NORTH')
  const [currency, setCurrency] = useState('USD')
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [refresh, setRefresh] = useState(0)
  const [report, setReport] = useState(null)
  const base = '/api/sellers/' + seller
  const sandbox = seller === 'LAB'
  const query = base + '/report?currency=' + currency
  const data = report?.query === query ? report.data : null

  useEffect(() => {
    const controller = new AbortController()
    setError('')
    request(query, { signal: controller.signal })
      .then((data) => {
        if (!controller.signal.aborted) setReport({ query, data })
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message)
      })
    return () => controller.abort()
  }, [query, refresh])

  async function importSales(file) {
    setError('')
    setResult(null)
    setBusy(true)
    try {
      const receipt = file
        ? await request(base + '/imports', {
            method: 'POST',
            body: file,
            headers: { 'Content-Type': 'text/csv' },
          })
        : await request(base + '/sync', { method: 'POST' })
      setResult(receipt)
      setReport(null)
      setRefresh((n) => n + 1)
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <a className="skip" href="#main">
        Skip to report
      </a>
      <header>
        <div className="wrap top">
          <div className="brand">
            <Layers size={26} strokeWidth={2.3} aria-hidden="true" />
            Orderflow
          </div>
          <span className="demo">Synthetic data</span>
          <label className="seller">
            <Store size={16} aria-hidden="true" />
            <span className="sr-only">Seller</span>
            <select
              aria-label="Seller"
              disabled={busy}
              value={seller}
              onChange={(e) => {
                setSeller(e.target.value)
                setResult(null)
              }}
            >
              <option value="NORTH">North Supply</option>
              <option value="SOUTH">South Studio</option>
              <option value="LAB">CSV Sandbox</option>
            </select>
          </label>
        </div>
      </header>
      <main className="wrap" id="main">
        <div className="heading">
          <div>
            <h1>Seller performance</h1>
            <p className="muted">
              {data?.daily.length
                ? data.daily[0].date + ' — ' + data.daily.at(-1).date
                : 'All recorded sales'}{' '}
              · {currency}
            </p>
          </div>
          <div className="tools">
            <select
              aria-label="Currency"
              value={currency}
              onChange={(e) => setCurrency(e.target.value)}
              disabled={busy}
            >
              <option>USD</option>
              <option>MXN</option>
            </select>
            <label className="upload">
              <ArrowUpFromLine size={16} aria-hidden="true" />
              Import CSV
              <input
                type="file"
                aria-label="Import CSV"
                accept=".csv,text/csv"
                disabled={busy}
                onChange={(e) => {
                  const file = e.target.files[0]
                  e.target.value = ''
                  if (file) importSales(file)
                }}
              />
            </label>
            <button
              disabled={busy}
              className="sync"
              onClick={() =>
                importSales(
                  sandbox ? new File([exampleCsv], 'mixed.csv', { type: 'text/csv' }) : undefined
                )
              }
            >
              {sandbox ? (
                <FileSpreadsheet size={16} aria-hidden="true" />
              ) : (
                <RefreshCw size={16} aria-hidden="true" />
              )}
              {busy ? 'Working…' : sandbox ? 'Load sample CSV' : 'Sync orders'}
            </button>
          </div>
        </div>
        <div role="status">
          <Receipt result={result} />
        </div>
        {error && (
          <div role="alert">
            {error} <button onClick={() => setRefresh((n) => n + 1)}>Reload report</button>
          </div>
        )}
        {data?.products.length > 0 && <Report key={query} data={data} />}
        {data?.products.length === 0 && (
          <section className="card empty">
            <PackageOpen size={56} strokeWidth={1.4} aria-hidden="true" />
            <h2>No sales in {currency} yet</h2>
            <p>
              {sandbox
                ? 'Load the USD sample to check duplicates, conflicting prices and invalid quantities. You can also import your own synthetic CSV.'
                : 'Sync a sample order feed or import a CSV file. The report will show sales, fees and contribution by product.'}
            </p>
          </section>
        )}
        {!data && !error && <p className="muted">Loading report…</p>}
      </main>
    </>
  )
}
