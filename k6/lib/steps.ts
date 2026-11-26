// A staircase of arrival rates for breakpoint-style studies, plus the bookkeeping that lets the
// end-of-test summary report every step on its own.
//
// k6 aggregates a whole run into one number per metric. To see where a system bends, each
// sample is tagged with the step it belongs to (`step:<rate>`, or `step:ramp` while the rate is
// moving), and a no-op threshold per step makes k6 keep that sub-metric in the summary — k6 only
// exports sub-metrics that some threshold names.
import exec from 'k6/execution';
import { Stage } from 'k6/options';

export interface Staircase {
  rates: number[];
  rampSeconds: number;
  holdSeconds: number;
}

export function stages(s: Staircase): Stage[] {
  return s.rates.flatMap((rate) => [
    { target: rate, duration: `${s.rampSeconds}s` },
    { target: rate, duration: `${s.holdSeconds}s` },
  ]);
}

export function totalSeconds(s: Staircase): number {
  return s.rates.length * (s.rampSeconds + s.holdSeconds);
}

/** The step the current moment of the test belongs to: its rate, or "ramp" between rates. */
export function currentStep(s: Staircase): string {
  const elapsed = (Date.now() - exec.scenario.startTime) / 1000;
  const period = s.rampSeconds + s.holdSeconds;
  const index = Math.floor(elapsed / period);
  if (index >= s.rates.length) return 'after';
  return elapsed - index * period < s.rampSeconds ? 'ramp' : String(s.rates[index]);
}

/** Tags every metric this VU emits from now on with the current step. */
export function tagStep(s: Staircase): void {
  exec.vu.metrics.tags.step = currentStep(s);
}

/** No-op thresholds that make k6 export one sub-metric per (scenario, step). */
export function stepThresholds(s: Staircase, scenarios: string[]): Record<string, string[]> {
  const out: Record<string, string[]> = {};
  for (const scenario of scenarios) {
    for (const rate of s.rates) {
      const tags = `{scenario:${scenario},step:${rate}}`;
      out[`http_req_duration${tags}`] = ['max>=0'];
      out[`http_req_failed${tags}`] = ['rate>=0'];
      out[`http_reqs${tags}`] = ['count>=0'];
    }
  }
  return out;
}
