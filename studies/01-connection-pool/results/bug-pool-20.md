### bug-pool-20

| Offered checkout/s | OK checkout/s | checkout p95 | checkout p99 | checkout errors | browse p95 | browse errors |
|---:|---:|---:|---:|---:|---:|---:|
| 25 | 25.0 | 112 ms | 134 ms | 0.0% | 3 ms | 0.0% |
| 50 | 50.0 | 109 ms | 150 ms | 0.0% | 2 ms | 0.0% |
| 75 | 75.0 | 109 ms | 176 ms | 0.0% | 2 ms | 0.0% |
| 100 | 100.0 | 110 ms | 184 ms | 0.0% | 1 ms | 0.0% |
| 150 | 150.0 | 117 ms | 188 ms | 0.0% | 1 ms | 0.0% |
| 200 | 190.1 | 2.47 s | 3.28 s | 0.0% | 2.38 s | 0.0% |
| 300 | 191.8 | 6.03 s | 6.90 s | 0.0% | 5.97 s | 0.0% |

- duration: 215 s
- requests failed: 0.0%
- dropped iterations: 3365 (k6 had no free VU when an arrival was due)
- VUs allocated (max): 1151
