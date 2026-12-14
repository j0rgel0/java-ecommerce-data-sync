import { test, before } from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { randomUUID } from 'node:crypto'
import { setTimeout as delay } from 'node:timers/promises'

const origin = process.env.ORDERFLOW_URL ?? 'http://127.0.0.1:18089'
const sample = await readFile(new URL('../examples/mixed.csv', import.meta.url))
const seller = () => 'T' + randomUUID().replaceAll('-', '').slice(0, 16).toUpperCase()
const path = (id, route) => origin + '/api/sellers/' + id + '/' + route
const upload = { method: 'POST', body: sample, headers: { 'content-type': 'text/csv' } }
async function json(id, route, options) {
  const response = await fetch(path(id, route), { ...options, signal: AbortSignal.timeout(20000) })
  const result = await response.json()
  assert.equal(response.status, options?.method === 'POST' ? 201 : 200, JSON.stringify(result))
  return result
}
before(async () => {
  for (let attempt = 0; attempt < 60; attempt++) {
    const response = await fetch(path('READY', 'report'), { signal: AbortSignal.timeout(2500) }).catch(
      () => null
    )
    if (response?.ok) return
    await delay(2000)
  }
  throw new Error('API did not start. Check docker compose logs app')
})

test('the application serves the dashboard and its compiled assets together', async () => {
  const home = await fetch(origin, { signal: AbortSignal.timeout(5000) })
  assert.equal(home.status, 200)
  const html = await home.text()
  assert.match(html, /Seller performance \| Orderflow/)
  for (const [pattern, type] of [
    [/src="(\/assets\/[^"]+\.js)"/, /javascript/],
    [/href="(\/assets\/[^"]+\.css)"/, /text\/css/],
  ]) {
    const match = html.match(pattern)
    assert.ok(match, 'Expected ' + pattern + ' in index.html')
    const resource = await fetch(origin + match[1], { signal: AbortSignal.timeout(5000) })
    assert.equal(resource.status, 200)
    assert.match(resource.headers.get('content-type'), type)
    assert.ok((await resource.text()).length > 0)
  }
})

test('a real PHP 429 and a repeated page boundary leave exactly eight imported lines', async () => {
  const first = await json('NORTH', 'sync', { method: 'POST' })
  assert.equal(first.pages, 3)
  assert.equal(first.retries, 1)
  assert.equal(first.inserted + first.duplicates, 9)
  assert.equal(first.rejected, 0)
  const second = await json('NORTH', 'sync', { method: 'POST' })
  assert.deepEqual([second.inserted, second.duplicates, second.rejected], [0, 9, 0])
  const usd = await json('NORTH', 'report')
  assert.deepEqual(
    [usd.units, usd.grossCents, usd.costCents, usd.feeCents, usd.profitCents],
    [68, 287450, 154475, 22375, 110600]
  )
  assert.equal(usd.daily.length, 7)
  assert.equal(usd.products.find((p) => p.sku === 'CAMP-MUG').profitCents, -650)
  const mxn = await json('NORTH', 'report?currency=MXN')
  assert.equal(mxn.profitCents, 59500)
})
test('two simultaneous uploads write a single copy and keep independent receipts', async () => {
  const id = seller()
  const receipts = await Promise.all([json(id, 'imports', upload), json(id, 'imports', upload)])
  assert.deepEqual(receipts.map((r) => r.inserted).sort(), [0, 2])
  assert.notEqual(receipts[0].id, receipts[1].id)
  for (const r of receipts) {
    assert.deepEqual(r.issues, [
      { line: 4, code: 'KEY_CONFLICT' },
      { line: 5, code: 'QUANTITY' },
    ])
    assert.deepEqual(await json(id, 'imports/' + r.id), r)
  }
  assert.equal((await json(id, 'report')).profitCents, 6000)
})
test('a missing upstream seller produces no partial data', async () => {
  const id = seller()
  const response = await fetch(path(id, 'sync'), { method: 'POST' })
  assert.equal(response.status, 502)
  assert.equal((await json(id, 'report')).grossCents, 0)
})
test('the report isolates two sellers that share an order ID', async () => {
  await json('SOUTH', 'sync', { method: 'POST' })
  assert.equal((await json('SOUTH', 'report')).units, 69)
  assert.equal((await json('NORTH', 'report')).units, 68)
})
