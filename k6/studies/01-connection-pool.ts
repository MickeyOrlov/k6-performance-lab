// Study 01 — where does checkout stop scaling, and why does the catalogue suffer with it?
//
// Open workload model: arrivals are scheduled by rate, not by how fast the shop answers, so a
// slow shop gets the same traffic a fast one does (a closed model would quietly back off and
// hide the problem). Two scenarios share the run:
//   checkout — a staircase of order rates, the load under study;
//   browse   — a constant 50 product reads/s, the bystander: it never changes, so any change in
//              its latency is caused by checkout.
// Every sample is tagged with its step, and the summary reports each step on its own.
import { Options } from 'k6/options';
import { getProduct, placeOrder, randomBasket, randomProductId } from '../lib/shop.ts';
import { stages, stepThresholds, Staircase, tagStep, totalSeconds } from '../lib/steps.ts';
import { overall, stepTable, SummaryData } from '../lib/report.ts';

const STAIRS: Staircase = { rates: [25, 50, 75, 100, 150, 200, 300], rampSeconds: 5, holdSeconds: 25 };
const BROWSE_RATE = 50;

export const options: Options = {
  scenarios: {
    checkout: {
      executor: 'ramping-arrival-rate',
      exec: 'checkout',
      startRate: 0,
      timeUnit: '1s',
      stages: stages(STAIRS),
      // Little's law: VUs needed = rate × response time. 300/s at 3 s would need 900; the cap is
      // part of the experiment — when it is reached k6 records dropped_iterations instead.
      preAllocatedVUs: 100,
      maxVUs: 900,
    },
    browse: {
      executor: 'constant-arrival-rate',
      exec: 'browse',
      rate: BROWSE_RATE,
      timeUnit: '1s',
      duration: `${totalSeconds(STAIRS)}s`,
      preAllocatedVUs: 20,
      maxVUs: 300,
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
  thresholds: {
    // The service levels the shop is judged against. They fail on purpose in the broken variant;
    // the study reads the per-step table, not only this verdict.
    'http_req_duration{scenario:browse}': ['p(95)<200'],
    'http_req_duration{scenario:checkout}': ['p(95)<500'],
    http_req_failed: ['rate<0.01'],
    ...stepThresholds(STAIRS, ['checkout', 'browse']),
  },
};

export function checkout(): void {
  tagStep(STAIRS);
  placeOrder(randomBasket());
}

export function browse(): void {
  tagStep(STAIRS);
  getProduct(randomProductId());
}

export function handleSummary(data: SummaryData): Record<string, string> {
  const variant = __ENV.VARIANT || 'adhoc';
  const dir = __ENV.RESULTS_DIR || '/studies/01-connection-pool/results';
  const table = `### ${variant}\n\n${stepTable(data, STAIRS, 'checkout', 'browse')}\n\n${overall(data)}\n`;
  return {
    stdout: table,
    [`${dir}/${variant}.md`]: table,
    [`${dir}/${variant}.json`]: JSON.stringify(data, null, 2),
  };
}
