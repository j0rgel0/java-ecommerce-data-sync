# Code review exercise

Orderflow was built with help from OpenAI Codex. The examples use invented order IDs and values. The first issue below was reproduced during development. The remaining cases are review exercises with executable checks.

## 1. Why did a sync stop after the first page?

**Impact.** If the feed omitted `nextCursor`, the original Java record deserialized it as `null`. A successful response could end a sync early. The client could then report success on an incomplete snapshot.

**Reproduction.** [MarketplaceClientTest](../src/test/java/dev/orderflow/MarketplaceClientTest.java) starts a loopback HTTP server. It returns HTTP 200 with a row and no cursor field. Before the fix, the test failed because the client threw no exception. To run just this test with JDK 17, use `./mvnw -Dtest=MarketplaceClientTest test`.

**Change under review**

```diff
- record Page(List<String> rows, String nextCursor) {}
+ record Page(List<String> rows, @JsonProperty(required = true) String nextCursor) {}
```

- `rows` carries the data. [MarketplaceSync](../src/main/java/dev/orderflow/MarketplaceSync.java) separately rejects missing or empty rows.
- `required = true` makes the JSON key mandatory on the record constructor. An explicit `"nextCursor": null` still means the feed is complete. The PHP final page exercises that case end to end.
- [MarketplaceClient](../src/main/java/dev/orderflow/MarketplaceClient.java) converts decoding failures into an upstream error. The sync tries at most three times for a page. It returns HTTP 502 if retries run out. Fetching the pages finishes before the import begins.

**Review decision.** Keep the fix for this contract. An upstream provider that signals completion by omitting the key would need its own adapter. This code cannot detect a provider that sends an explicit final cursor too early. A snapshot ID and source-side totals would help reconcile that case.

## 2. Could a shorter formula change money?

Consider three units selling at 1,995 cents each. Each costs 1,000 cents to source. The line fee is 105 cents.

| Calculation | Result in cents |
| --- | ---: |
| `3 × (1995 − 1000) − 105` | 2,880 |
| `3 × (1995 − 1000 − 105)` | 2,670 |

The second expression charges 210 cents too much. Reject that change. [Reports](../src/main/java/dev/orderflow/Reports.java) groups values by product and day. [SalesApiTest](../src/test/java/dev/orderflow/SalesApiTest.java) asserts both results, repeats the import and checks the fee remains 105 cents.

## 3. Can two requests pass a duplicate check at the same time?

A lookup followed by an insert can race. The [schema](../src/main/resources/db/migration/V1__create_ledger.sql) enforces uniqueness per seller, order and line. [Ledger](../src/main/java/dev/orderflow/Ledger.java) first locks the guard row inside the batch transaction. The second writer observes committed values and records duplicates. A changed price produces `KEY_CONFLICT`.

The [HTTP suite](../tests/stack.test.mjs) sends two simultaneous copies of the same mixed file. It checks the insert counts are zero and two, both receipts are retrievable and the contribution stays at 6,000 cents. The Java suite forces the receipt insert to fail in H2 and checks that no sale survives. A replay then inserts both valid lines.

This coarse lock also queues unrelated sellers. A larger system could stage a file in a separate table, lock by seller, reconcile keys in bulk and publish a complete snapshot. Test overlapping sellers, deadlocks and interrupted workers before replacing the current design.

## 4. Could an older response overwrite a new selection?

Select North Supply and switch to South Studio while the first report is in flight. [App.jsx](../dashboard/src/App.jsx) cancels the obsolete request and only displays a report matching the selected seller and currency. [App.test.jsx](../dashboard/src/App.test.jsx) resolves the original request last and checks that the old product stays hidden.

## A useful prompt for an AI-assisted review

> Trace the import from HTTP input to committed receipt. Find a counterexample where a retry changes revenue or hides a failed page. Cite the method that permits it, propose the smallest reproducer and explain which invariant the patch preserves.

Review the cited code, calculate one order by hand, run the failing test, inspect the proposed diff and run the full suite. Treat unsupported assumptions about fees, authentication and third-party APIs as open questions.
