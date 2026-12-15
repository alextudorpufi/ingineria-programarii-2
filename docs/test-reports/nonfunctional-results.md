| Area | Scenario | Metric | Value | Budget | Status |
|---|---|---|---|---|---|
| load | health burst | p99_latency | 40 ms | 5000 | PASS |
| load | health burst | requests | 200 requests |  | PASS |
| load | health burst | wall_time | 62 ms |  | PASS |
| load | lead feed read | max_latency | 69 ms | 15000 | PASS |
| load | lead feed read | p95_latency | 44 ms | 5000 | PASS |
| load | lead feed read | requests | 240 requests |  | PASS |
| stress | concurrent lead claim | accepted_claims | 4 claims | 4 | PASS |
| stress | concurrent lead claim | contenders | 16 clients |  | PASS |
| stress | concurrent lead claim | ledger_purchase_rows | 4 rows | 4 | PASS |
| stress | concurrent lead claim | rejected_claims | 12 claims | 12 | PASS |
| stress | concurrent lead claim | winner_debits | 4 debits | 4 | PASS |
| recovery | insufficient-credit claim burst | balance_after_rollback | 10 credits | 10 | PASS |
| recovery | insufficient-credit claim burst | ledger_purchase_rows | 0 rows | 0 | PASS |
| recovery | insufficient-credit claim burst | recovered_claim_status | 201 http | 201 | PASS |
| recovery | insufficient-credit claim burst | rejected_claims | 8 claims | 8 | PASS |
| recovery | post-burst health | health_status | 200 http | 200 | PASS |
| recovery | invalid-input burst | requests | 40 requests | 40 | PASS |
| recovery | invalid-input burst | server_errors | 0 responses | 0 | PASS |
| scalability | concurrent lead creation | persisted | 20 rows | 20 | PASS |
| scalability | concurrent lead creation | writes | 20 requests | 20 | PASS |
| scalability | large category read | latency | 9 ms | 3000 | PASS |
| scalability | large category read | rows_returned | 30 rows | 30 | PASS |
| scalability | paged category read | dataset_size | 30 rows | 30 | PASS |
| scalability | paged category read | duplicate_rows | 0 rows | 0 | PASS |
| scalability | paged category read | oversized_page_clamp | 100 rows | 100 | PASS |
| scalability | paged category read | page_size | 10 rows | 10 | PASS |
| scalability | paged category read | total_elements | 30 rows | 30 | PASS |
| security | login brute force | failed_login_status | 401 http | 401 | PASS |
| security | login brute force | login_budget | 2 attempts | 2 | PASS |
| security | login brute force | retry_after_present | true boolean | true | PASS |
| security | login brute force | throttled_status | 429 http | 429 | PASS |
| security | forged JWT | tampered_signature_status | 401 http | 401 | PASS |
| security | forged JWT | unsigned_token_status | 401 http | 401 | PASS |
| security | SQL injection input | injected_category_matches | 0 rows | 0 | PASS |
| security | SQL injection input | injected_status_response | 400 http | 400 | PASS |
| security | oversized payload | payload_bytes | 2197152 bytes | > 2097152 | PASS |
| security | oversized payload | response_status | 413 http | 413 | PASS |
| security | stored markup | content_type | application/json header | application/json | PASS |
| security | stored markup | payload_round_trip | true boolean | true | PASS |
