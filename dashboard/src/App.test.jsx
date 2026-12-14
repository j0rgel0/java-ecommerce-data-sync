// @vitest-environment jsdom
import React from 'react'
import { afterEach, expect, it, vi } from 'vitest'
import { act, cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import App from './App.jsx'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})
const report = {
  currency: 'USD',
  units: 3,
  grossCents: 5000,
  costCents: 3500,
  feeCents: 200,
  profitCents: 1300,
  products: [
    { sku: 'CUP', units: 2, grossCents: 4000, costCents: 2000, feeCents: 100, profitCents: 1900 },
    { sku: 'LAMP', units: 1, grossCents: 1000, costCents: 1500, feeCents: 100, profitCents: -600 },
  ],
  daily: [{ date: '2026-04-01', grossCents: 5000, profitCents: 1300 }],
}
const ok = (body) => new Response(JSON.stringify(body), { status: 200 })
const empty = {
  ...report,
  products: [],
  daily: [],
  units: 0,
  grossCents: 0,
  costCents: 0,
  feeCents: 0,
  profitCents: 0,
}
it('shows loss in dollars and filters products without changing the total', async () => {
  const user = userEvent.setup()
  vi.stubGlobal('fetch', async () => ok(report))
  render(<App />)
  const loss = await screen.findByRole('row', { name: /LAMP/ })
  expect(within(loss).getByText('-$6.00')).toBeTruthy()
  await user.type(screen.getByRole('searchbox'), 'lamp')
  expect(screen.queryByText('CUP')).toBeNull()
  expect(screen.getAllByText('$13.00').length).toBeGreaterThan(0)
})
it('shows empty state, syncs once, and displays the persisted result', async () => {
  let saved = false
  vi.stubGlobal('fetch', async (url, init) => {
    if (url.endsWith('/sync') && init?.method === 'POST') {
      saved = true
      return ok({ inserted: 2, duplicates: 1, rejected: 0, issues: [], pages: 2, retries: 1 })
    }
    return ok(saved ? report : empty)
  })
  render(<App />)
  await screen.findByText(/no sales/i)
  await userEvent.click(screen.getByRole('button', { name: /sync orders/i }))
  expect(await screen.findByText('CUP')).toBeTruthy()
  expect(screen.getByRole('status').textContent).toMatch(/2 (new|inserted)/i)
})
it('does not relabel USD data as MXN after a failed request', async () => {
  vi.stubGlobal('fetch', async (url) =>
    url.includes('currency=MXN') ? new Response('', { status: 503 }) : ok(report)
  )
  render(<App />)
  await screen.findByText('CUP')
  await userEvent.selectOptions(screen.getByLabelText('Currency'), 'MXN')
  expect(await screen.findByRole('alert')).toBeTruthy()
  expect(screen.queryByText('CUP')).toBeNull()
})
it('ignores out of order responses when switching sellers', async () => {
  let resolveOld
  vi.stubGlobal('fetch', (url) =>
    url.includes('NORTH')
      ? new Promise((resolve) => {
          resolveOld = resolve
        })
      : Promise.resolve(ok(empty))
  )
  render(<App />)
  await userEvent.selectOptions(screen.getByLabelText('Seller'), 'SOUTH')
  await screen.findByText(/no sales/i)
  await act(async () => resolveOld(ok(report)))
  expect(screen.queryByText('CUP')).toBeNull()
})
it('sends the original bytes and exposes the rejected line number', async () => {
  let received
  vi.stubGlobal('fetch', async (url, init) => {
    if (url.endsWith('/imports')) {
      received = init.body
      return ok({
        inserted: 0,
        duplicates: 0,
        rejected: 1,
        pages: 0,
        retries: 0,
        issues: [{ line: 2, code: 'QUANTITY' }],
      })
    }
    return ok(empty)
  })
  render(<App />)
  const file = new File(['order_id,line_id\nA,1'], 'sample.csv', { type: 'text/csv' })
  await userEvent.upload(screen.getByLabelText('Import CSV'), file)
  expect(await screen.findByText(/Line 2/)).toBeTruthy()
  expect(received).toBe(file)
})
it('renders a date-specific accessible table for the chart', async () => {
  vi.stubGlobal('fetch', async () => ok(report))
  render(<App />)
  const summary = await screen.findByText('Daily values')
  await userEvent.click(summary)
  const chartTable = screen.getByRole('table', { name: 'Daily sales and contribution' })
  expect(within(chartTable).getByText('2026-04-01')).toBeTruthy()
  expect(within(chartTable).getByText('$50.00')).toBeTruthy()
})

it('runs the mixed CSV in its own sandbox without modifying the feed sellers', async () => {
  const posts = []
  vi.stubGlobal('fetch', async (url, options) => {
    if (options?.method === 'POST') {
      posts.push([url, options.body])
      return ok({
        inserted: 2,
        duplicates: 1,
        rejected: 2,
        pages: 0,
        retries: 0,
        issues: [
          { line: 4, code: 'KEY_CONFLICT' },
          { line: 5, code: 'QUANTITY' },
        ],
      })
    }
    return ok(empty)
  })
  render(<App />)
  await userEvent.selectOptions(screen.getByLabelText('Seller'), 'LAB')
  expect(screen.queryByRole('button', { name: /sync orders/i })).toBeNull()
  await userEvent.click(screen.getByRole('button', { name: /load sample csv/i }))
  expect(await screen.findByText(/Line 4 · KEY_CONFLICT/)).toBeTruthy()
  expect(posts).toHaveLength(1)
  expect(posts[0][0]).toBe('/api/sellers/LAB/imports')
  expect(posts[0][1].name).toBe('mixed.csv')
  expect(posts[0][1].size).toBeGreaterThan(200)
})

it('clears the product filter when switching seller and preserves the full report totals', async () => {
  vi.stubGlobal('fetch', async () => ok(report))
  render(<App />)
  await userEvent.click(await screen.findByRole('checkbox', { name: 'Losses only' }))
  expect(screen.getByText('LAMP')).toBeTruthy()
  expect(screen.queryByText('CUP')).toBeNull()
  expect(screen.getAllByText('$50.00').length).toBeGreaterThan(0)
  await userEvent.selectOptions(screen.getByLabelText('Seller'), 'SOUTH')
  expect(await screen.findByText('CUP')).toBeTruthy()
})
