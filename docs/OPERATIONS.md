# Operating Orderflow

## Local checks

Run commands from the repository root. The MySQL volume persists between starts. The demo binds to `127.0.0.1:18089`. To use another port, set `APP_PORT` before starting Compose and point `ORDERFLOW_URL` at the same origin for the Node test runner.

```sh
docker compose ps
docker compose logs --tail=80 app
curl "http://127.0.0.1:18089/api/sellers/READY/report"
docker compose exec -T marketplace php test.php
node --test tests/stack.test.mjs
```

The readiness check exercises the report queries. A successful empty report is normal for `READY`. The stack tests write synthetic records. Run them against a disposable demo or a separate Compose project with its own port. The tests assume `NORTH` and `SOUTH` contain only the two fixture feeds.

| Symptom | Inspect | Next action |
| --- | --- | --- |
| MySQL still starting | `docker compose ps` | The first start creates the data directory. Wait for a healthy database before diagnosing the Java app. |
| HTTP 502 during sync | PHP service status and app logs | Check the seller name and page contract. Try again after the upstream responds. Failed page fetches happen before the database write. |
| HTTP 201 with rejections | Receipt `issues` and source row | Check the line and error code. A key conflict requires review of the original sale. Changing the ID to evade a conflict would count revenue twice. |
| Client timeout after submit | Receipt if available, followed by a seller report | Replay the same file. A second receipt is expected. The ledger preserves the original sale. |
| Correct totals under the wrong currency | Network request and selected currency | Check the requested URL and the report’s currency. Never combine cent values across currencies. |

For a local restart run `docker compose restart app`, wait for health, and rerun the report. To release the containers while retaining sales use `docker compose down`.

## Schema changes and recovery

[Flyway V1](../src/main/resources/db/migration/V1__create_ledger.sql) creates the ledger, receipt table, guard row and report index. Spring Batch initializes its own metadata tables in the local demo. A failed import rolls back its sales and receipt together. Schema recovery is a separate operation.

1. Record the image digest, current Flyway version, row counts and totals by seller and currency. Pause writers and verify a restorable backup on an isolated database.
2. Keep applied migrations immutable. Introduce a new version for each schema change. Prefer additive changes that leave the prior application compatible. Test the new schema against a restored copy with imports, replays and report comparisons.
3. Apply the reviewed migration once. Run the readiness check, compare the reports and inspect rejected rows before resuming writers.
4. If the change fails, stop writers. If the schema remains compatible, switch back to the previous image and recheck the recorded totals. Otherwise restore the backup to a separate database, reconcile intervening receipts, verify the totals and switch the application endpoint after review. Keep the failed database for diagnosis.

A useful reconciliation query follows.

```sql
SELECT seller_id, currency, COUNT(*) AS line_count,
       SUM(quantity * price_cents) AS gross_cents,
       SUM(quantity * (price_cents - cost_cents) - fee_cents) AS contribution_cents
FROM sale_line
GROUP BY seller_id, currency
ORDER BY seller_id, currency
```

## Proposed private EC2 and RDS sandbox

[compose.ec2.yaml](../deploy/compose.ec2.yaml) is an offline configuration exercise. It describes a single application image on an existing EC2 host with an existing MySQL database in RDS. It creates no cloud resources. The file was checked with Compose configuration validation only. Cloud connectivity, credentials, certificate trust and failover remain untested.

- Supply a reviewed image by digest, a private test feed using the PHP contract and a prepared `orderflow` database. The template disables runtime migrations and schema initialization. Apply Flyway migrations and the matching Spring Batch MySQL metadata schema through a separate migration process first.
- Configure database access only from the application host. Set up the JVM trust store for the database certificate chain and verify the host name. Keep the endpoint private. The template binds the dashboard to loopback.
- Use an application database user with the necessary data permissions. Provide a file readable by UID 10001 from outside the checkout as `RDS_PASSWORD_FILE`. The container imports it as `spring.datasource.password`. Never commit secrets or pass customer data into this demo.
- Before exposing a real system, add authentication, seller authorization, request limits, retention rules, structured observability and a provider-specific adapter. The PHP fixture and `X-Demo-Attempt` header are test facilities.

To check the template offline, set `ORDERFLOW_IMAGE`, `RDS_HOST`, `RDS_USER`, `RDS_PASSWORD_FILE` and `MARKETPLACE_URL` to dummy values as in the [CI workflow](../.github/workflows/ci.yml), then run `docker compose -f deploy/compose.ec2.yaml config --quiet`. This only parses the configuration.
