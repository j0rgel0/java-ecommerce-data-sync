import React, { useState } from 'react'
import { Banknote, Boxes, ChartNoAxesCombined, Search, Percent } from 'lucide-react'

const dateFormat = new Intl.DateTimeFormat('en-US', { month: 'short', day: 'numeric', timeZone: 'UTC' })
const dateLabel = (iso) => dateFormat.format(new Date(iso + 'T00:00:00Z'))
const margin = (profit, sales) => (sales ? ((100 * profit) / sales).toFixed(1) + '%' : '—')

function Metric({ label, value, icon: Icon }) {
  return (
    <div className="metric">
      <dt>
        <Icon size={17} aria-hidden="true" />
        {label}
      </dt>
      <dd>{value}</dd>
    </div>
  )
}

function Trend({ days, money }) {
  const [dayIndex, setDayIndex] = useState(null)
  const day = days[dayIndex]
  const series = days.flatMap((d) => [d.grossCents, d.profitCents])
  const low = Math.min(0, ...series),
    high = Math.max(1, ...series)
  const x = (i) => (days.length === 1 ? 320 : 6 + (628 * i) / (days.length - 1))
  const y = (v) => 154 - (141 * (v - low)) / (high - low)
  const coords = (key) => days.map((d, i) => x(i) + ',' + y(d[key])).join(' ')
  const showPoint = (e) => {
    const r = e.currentTarget.getBoundingClientRect()
    const idx = Math.round(((e.clientX - r.left) / r.width) * (days.length - 1))
    setDayIndex(Math.max(0, Math.min(idx, days.length - 1)))
  }
  const ticks =
    days.length <= 7
      ? days
      : days.filter((_, i) => i % Math.ceil((days.length - 1) / 6) === 0 || i === days.length - 1)
  return (
    <section className="card trend">
      <div className="card-title">
        <h2>Sales trend</h2>
        <span className="muted">
          {days.length} selling {days.length === 1 ? 'day' : 'days'}
        </span>
      </div>
      <div className="legend">
        {day && <strong>{dateLabel(day.date)}</strong>}
        <span>Sales {day && money(day.grossCents)}</span>
        <span>Contribution {day && money(day.profitCents)}</span>
      </div>
      <div className="graph" aria-hidden="true">
        <div className="ticks">
          {[high, Math.round((high + low) / 2), low].map((v, i) => (
            <span key={i}>{money(v)}</span>
          ))}
        </div>
        <div className="plot">
          <svg
            viewBox="0 0 640 170"
            preserveAspectRatio="none"
            onPointerMove={showPoint}
            onPointerLeave={() => setDayIndex(null)}
          >
            <defs>
              <linearGradient id="wash" x1="0" y1="0" x2="0" y2="1">
                <stop stopColor="#22b18b" stopOpacity=".20" />
                <stop offset="1" stopColor="#22b18b" stopOpacity=".01" />
              </linearGradient>
            </defs>
            {[13, 83.5, 154].map((v) => (
              <path key={v} d={'M0 ' + v + ' H640'} stroke="#dbe5e1" strokeDasharray="4 4" />
            ))}
            {low < 0 && <path d={'M0 ' + y(0) + ' H640'} stroke="#a0b3ad" />}
            <polygon
              points={
                x(0) + ',' + y(0) + ' ' + coords('grossCents') + ' ' + x(days.length - 1) + ',' + y(0)
              }
              fill="url(#wash)"
            />
            {day && <path d={'M' + x(dayIndex) + ' 0 V160'} stroke="#809891" strokeDasharray="3 3" />}
            {['grossCents', 'profitCents'].map((k, n) => (
              <g key={k} stroke={n ? '#6551cd' : '#008462'}>
                <polyline
                  points={coords(k)}
                  fill="none"
                  strokeLinejoin="round"
                  strokeWidth="2.6"
                  vectorEffect="non-scaling-stroke"
                />
                {days.map((d, i) =>
                  days.length <= 20 || dayIndex === i ? (
                    <circle
                      key={d.date}
                      cx={x(i)}
                      cy={y(d[k])}
                      r={dayIndex === i ? 5 : 3.4}
                      fill="white"
                      strokeWidth="2"
                    />
                  ) : null
                )}
              </g>
            ))}
          </svg>
          <div className="dates">
            {ticks.map((d) => (
              <span key={d.date}>{dateLabel(d.date)}</span>
            ))}
          </div>
        </div>
      </div>
      <details>
        <summary>Daily values</summary>
        <div className="scroll" tabIndex={0} role="region" aria-label="Daily values">
          <table>
            <caption className="sr-only">Daily sales and contribution</caption>
            <thead>
              <tr>
                <th scope="col">Date</th>
                <th scope="col">Sales</th>
                <th scope="col">Contribution</th>
              </tr>
            </thead>
            <tbody>
              {days.map((d) => (
                <tr key={d.date}>
                  <th scope="row">{d.date}</th>
                  <td data-label="Sales">{money(d.grossCents)}</td>
                  <td data-label="Contribution">{money(d.profitCents)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </section>
  )
}

function Breakdown({ data, money }) {
  const { grossCents: g, costCents: c, feeCents: f, profitCents: p } = data
  const total = Math.max(g, c + f, 1)
  const cut = (v) => (v * 100) / total + '%'
  const fill =
    'conic-gradient(#008462 0 ' +
    cut(Math.max(0, p)) +
    ', #b0e5cf 0 ' +
    cut(Math.max(0, p) + c) +
    ', #6551cd 0)'
  return (
    <section className="card split">
      <h2>Sales breakdown</h2>
      <div className="ring" style={{ background: g > 0 && p >= 0 ? fill : '#e0e8e5' }} aria-hidden="true">
        <div>
          <b>{margin(p, g)}</b>
          <span>Margin</span>
        </div>
      </div>
      <dl>
        {[
          ['Contribution', p],
          ['Product cost', c],
          ['Fees', f],
        ].map(([k, v]) => (
          <div key={k}>
            <dt>{k}</dt>
            <dd className={v < 0 ? 'negative' : ''}>{money(v)}</dd>
          </div>
        ))}
      </dl>
    </section>
  )
}

function Products({ products, money }) {
  const [query, setQuery] = useState('')
  const [loss, setLoss] = useState(false)
  const rows = products.filter(
    (p) => p.sku.includes(query.toUpperCase().trim()) && (!loss || p.profitCents < 0)
  )
  return (
    <section className="card products">
      <div className="card-title">
        <h2>Product performance</h2>
        <div className="table-tools">
          <label className="loss">
            <input type="checkbox" checked={loss} onChange={(e) => setLoss(e.target.checked)} />
            Losses only
          </label>
          <label className="search">
            <Search aria-hidden="true" size={16} />
            <input
              type="search"
              aria-label="Search by SKU"
              placeholder="Search by SKU"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </label>
        </div>
      </div>
      <div className="scroll" tabIndex={0} role="region" aria-label="Products">
        <table>
          <caption className="sr-only">Contribution by SKU</caption>
          <thead>
            <tr>
              {['SKU', 'Units', 'Sales', 'Product cost', 'Fees', 'Contribution', 'Margin'].map((k) => (
                <th scope="col" key={k}>
                  {k}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((p) => (
              <tr key={p.sku}>
                <th scope="row">{p.sku}</th>
                <td data-label="Units">{p.units}</td>
                <td data-label="Sales">{money(p.grossCents)}</td>
                <td data-label="Product cost">{money(p.costCents)}</td>
                <td data-label="Fees">{money(p.feeCents)}</td>
                <td data-label="Contribution" className={p.profitCents < 0 ? 'negative' : 'positive'}>
                  {money(p.profitCents)}
                </td>
                <td data-label="Margin">
                  <span className={p.profitCents < 0 ? 'badge negative' : 'badge'}>
                    {margin(p.profitCents, p.grossCents)}
                  </span>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {!rows.length && <p className="no-match">No products match these filters.</p>}
    </section>
  )
}

export default function Report({ data }) {
  const format = new Intl.NumberFormat('en-US', { style: 'currency', currency: data.currency })
  const money = (v) => format.format(v / 100)
  return (
    <>
      <dl className="metrics">
        <Metric label="Gross sales" icon={Banknote} value={money(data.grossCents)} />
        <Metric label="Contribution" icon={ChartNoAxesCombined} value={money(data.profitCents)} />
        <Metric
          label="Contribution margin"
          icon={Percent}
          value={margin(data.profitCents, data.grossCents)}
        />
        <Metric label="Units sold" icon={Boxes} value={data.units.toLocaleString('en-US')} />
      </dl>
      <div className="charts">
        <Trend days={data.daily} money={money} />
        <Breakdown data={data} money={money} />
      </div>
      <Products products={data.products} money={money} />
      <p className="footnote">
        Contribution equals sales less product costs and per-line fees. Excludes taxes, refunds,
        advertising and overhead.
      </p>
    </>
  )
}
