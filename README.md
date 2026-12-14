# Orderflow

**A Java order importer, a PHP marketplace simulator and a React contribution dashboard.** A seller should be able to retry a failed sync without counting the same sale twice. This project makes that rule easy to test. Two fictional stores, a throttled request and a repeated order line give the dashboard a predictable result.

## Run the three demos

Install Docker with Compose v2, open the repository root and run the following command. The first build downloads dependencies and initializes MySQL. The build runs the Java and React tests.

```sh
docker compose up --build -d --wait --wait-timeout 400
```

Open [Orderflow on localhost](http://127.0.0.1:18089/). Everything runs locally. The UI and API share one origin. MySQL and the simulated marketplace stay on the Compose network.

| Demo | Try it in the dashboard | Expected result with a fresh database |
| --- | --- | --- |
| 1 · CSV validation | Choose **CSV Sandbox**, select **USD** and click **Load sample CSV**. Expand **Review rejected rows**. | Two lines saved, one duplicate, two rejected. Line 4 changes an existing price. Line 5 has zero units. Contribution is USD 60.00. |
| 2 · Order sync | Select **North Supply** and click **Sync orders** twice. | First run saves eight lines across two currencies. One line overlaps. The replay saves zero lines and counts nine duplicates. Each run reads three pages and retries once. |
| 3 · Profitability | Stay on **North Supply**. Check **Losses only** in USD, expand **Daily values**, then switch to MXN. | Only `CAMP-MUG` loses money in USD. Its contribution is −6.50 USD. The separate MXN report shows 595.00 MXN in contribution. |

**Replaying a demo is safe.** If the stack tests already ran, both stores already contain their sample orders. Use the sandbox for additional synthetic files so the two fixtures keep their expected totals. To stop the services and keep the data, run `docker compose down`.

## What the numbers mean

For North Supply in USD, 68 units generate 2,874.50 in sales. Subtract 1,544.75 in product costs and 223.75 in fees to get **1,106.00 in contribution** and a **38.5% margin**. The API returns integer cents. It charges each fee once per order line, including lines with multiple units. Contribution excludes returns, advertising, tax and overhead. The code never converts between currencies.

## How it works

```mermaid
flowchart LR
    UI[React dashboard] -->|CSV or sync| API[Spring Boot API]
    API -->|Paged GET| PHP[PHP feed]
    PHP -->|Rows or 429| API
    API --> Batch[Spring Batch]
    Batch -->|Sales and receipt| DB[(MySQL)]
    DB -->|By SKU and selling day| API
    API -->|Report in cents| UI
```

- [Import path](src/main/java/dev/orderflow/ImportService.java) bounds the input, validates its header and encoding, and launches one job. A [Spring Batch step](src/main/java/dev/orderflow/BatchConfiguration.java) writes the accepted rows and the receipt in one transaction.
- [Marketplace sync](src/main/java/dev/orderflow/MarketplaceSync.java) fetches all pages before it writes. The [PHP simulator](marketplace/feed.php) throttles the first attempt at page two. It repeats one sale when the client retries. A missing cursor field is an error. An explicit JSON `null` ends the feed.
- [Ledger](src/main/java/dev/orderflow/Ledger.java) uses the primary key `(seller_id, order_id, line_id)`. Identical replays are counted. Conflicting versions are flagged for review and leave the original intact. A database lock serializes these small writes across concurrent requests.
- [Reports](src/main/java/dev/orderflow/Reports.java) reads a consistent snapshot for one seller and currency. [React](dashboard/src/App.jsx) discards stale responses when the selection changes. Product filters leave store-level totals untouched.

## Try the API

The following examples use `curl`. On Windows use `curl.exe`. Run them from the repository root.

```sh
curl -X POST http://127.0.0.1:18089/api/sellers/NORTH/sync
curl "http://127.0.0.1:18089/api/sellers/NORTH/report?currency=USD"
curl -H "Content-Type: text/csv" --data-binary "@examples/mixed.csv" http://127.0.0.1:18089/api/sellers/LAB/imports
```

| Route under `/api/sellers/{seller}` | Behavior |
| --- | --- |
| `POST /imports` | Takes raw UTF-8 CSV. Returns HTTP 201 with a new receipt and physical line numbers for rejected rows. |
| `GET /imports/{id}` | Returns the receipt under its original seller. A different seller gets HTTP 404. |
| `POST /sync` | Reads the synthetic `NORTH` or `SOUTH` feed. An unavailable or incomplete feed returns HTTP 502 before import. |
| `GET /report?currency=USD` | Returns store totals and arrays named `daily` and `products`. Supports USD and MXN. |

Use [mixed.csv](examples/mixed.csv) as a template. The supported subset allows a header and up to 1,000 physical data rows within 1 MiB. Fields can have outer quotes. Embedded commas, quotes and line breaks are outside this format. IDs are 1–32 uppercase letters, digits, underscores or hyphens, starting with a letter or digit. Quantity ranges from 1 to 10,000. Amounts use a decimal point, at most six whole digits and up to two decimals. Dates use `YYYY-MM-DD`.

A bad header or invalid UTF-8 returns HTTP 400. Oversized uploads return 413. A valid file can contain individual bad rows. Check `rejected` and `issues` even on HTTP 201.

## Verify

With the stack running and Node.js 24 available, run the two remaining suites.

```sh
docker compose exec -T marketplace php test.php
node --test tests/stack.test.mjs
```

| Suite | Cases | What it checks |
| --- | ---: | --- |
| [JUnit, MockMvc and Mockito](src/test/java/dev/orderflow) | 20 | Import rules, rollback on receipt failure, HTTP parsing, retries, seller and currency isolation |
| [PHP CLI](marketplace/test.php) | 7 | Page boundaries, throttling, overlapping rows and invalid inputs |
| [Vitest and Testing Library](dashboard/src/App.test.jsx) | 8 | Stale requests, loss filters, upload bytes, accessible chart data and the sandbox |
| [Running stack](tests/stack.test.mjs) | 5 | Compiled UI assets, real HTTP calls, concurrent imports, receipts and MySQL totals |

To run the Java suite outside Docker, use JDK 17 with `./mvnw verify` or `.\mvnw.cmd verify` on Windows. The tests use isolated H2 databases. One case deliberately forces a database constraint failure. A successful test confirms the sales were rolled back. For the interface, run `npm ci`, `npm test` and `npm run build` inside `dashboard/`. The [CI workflow](.github/workflows/ci.yml) combines the suites on an isolated runner.

## Scope and engineering notes

This is an AI-assisted portfolio project with synthetic data. It uses a custom feed contract. It has no Amazon credentials or live marketplace connection. The demo has no login or tenant authorization. Keep it on loopback and use fictional data only.

- [Review a real pagination defect and trace the money calculation](docs/REVIEW.md)
- [Operate the local stack, plan schema changes and review an optional EC2/RDS design](docs/OPERATIONS.md)
