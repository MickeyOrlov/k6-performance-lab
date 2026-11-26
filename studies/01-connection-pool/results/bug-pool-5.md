### bug-pool-5

| Offered checkout/s | OK checkout/s | checkout p95 | checkout p99 | checkout errors | browse p95 | browse errors |
|---:|---:|---:|---:|---:|---:|---:|
| 25 | 25.0 | 111 ms | 149 ms | 0.0% | 3 ms | 0.0% |
| 50 | 49.4 | 2.25 s | 4.26 s | 0.4% | 2.14 s | 0.3% |
| 75 | 55.0 | 10.40 s | 10.74 s | 12.3% | 9.83 s | 9.4% |
| 100 | 57.2 | 17.64 s | 17.98 s | 19.6% | 17.45 s | 19.4% |
| 150 | 44.7 | 18.20 s | 18.49 s | 22.1% | 18.22 s | 22.2% |
| 200 | 45.8 | 17.69 s | 17.80 s | 22.6% | 17.69 s | 21.3% |
| 300 | 47.5 | 17.44 s | 17.53 s | 22.0% | 17.40 s | 16.8% |

- duration: 225 s
- requests failed: 13.5%
- dropped iterations: 18488 (k6 had no free VU when an arrival was due)
- VUs allocated (max): 1200
