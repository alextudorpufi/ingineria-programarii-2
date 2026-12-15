# Non-functional test reports

The non-functional suite writes its measurements automatically; no manual
collection step is required.

## Where the reports go

After every non-functional test class, `NonFunctionalReportExtension` writes:

- `backend/marketplace-integration-tests/target/nonfunctional-reports/<TestClass>.csv`
  — the rows produced by that class.
- `backend/marketplace-integration-tests/target/nonfunctional-reports/nonfunctional-results.csv`
  — every row collected in the JVM, sorted by area.
- `backend/marketplace-integration-tests/target/nonfunctional-reports/nonfunctional-results.md`
  — the same data as a Markdown table, ready to paste into a pull request.

Override the output directory with `-Dnft.report.dir=<path>`.

## How to run

```bash
cd backend
./mvnw -B -pl marketplace-integration-tests -am test \
  -Dtest='ro.marketplace.nonfunctional.**' \
  -Dsurefire.failIfNoSpecifiedTests=false
```

The full `./mvnw -B clean verify` also produces the reports, alongside the
functional end-to-end, unit, integration, migration, and ArchUnit suites.

Load budgets can be adjusted with `-Dnft.load.p95-budget-ms=...` and
`-Dnft.load.max-budget-ms=...`.

## CSV columns

| Column | Meaning |
|---|---|
| `area` | `load`, `stress`, `recovery`, `scalability`, or `security` |
| `test_class` / `test_method` | The JUnit test that produced the observation |
| `scenario` | The scenario being measured |
| `metric` | The measured attribute, for example `p95_latency` |
| `value` / `unit` | The observed value and its unit |
| `budget` | The threshold the value was compared with, when applicable |
| `status` | `PASS` or `FAIL` |
| `details` | Short context for the measurement |

The files in this directory are a committed snapshot of one run. Regenerate
them by running the suite and copying `target/nonfunctional-reports/*` over
this directory.
