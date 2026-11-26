// End-of-test output: the raw k6 summary as JSON (the evidence) and a per-step markdown table
// (the reading). Uses only the documented handleSummary data: metrics.<name>.values.
import { Staircase } from './steps.ts';

type Values = Record<string, number>;
export interface SummaryData {
  metrics: Record<string, { values: Values }>;
  state: { testRunDurationMs: number };
}

function values(data: SummaryData, metric: string, tags: string): Values | undefined {
  return data.metrics[`${metric}{${tags}}`]?.values;
}

function ms(v: number | undefined): string {
  if (v === undefined) return '—';
  return v >= 1000 ? `${(v / 1000).toFixed(2)} s` : `${v.toFixed(0)} ms`;
}

function pct(v: number | undefined): string {
  return v === undefined ? '—' : `${(v * 100).toFixed(1)}%`;
}

/** One row per step: offered rate, what came through, latency and errors of each scenario. */
export function stepTable(data: SummaryData, s: Staircase, main: string, background?: string): string {
  let head = `| Offered ${main}/s | OK ${main}/s | ${main} p95 | ${main} p99 | ${main} errors |`;
  let rule = '|---:|---:|---:|---:|---:|';
  if (background) {
    head += ` ${background} p95 | ${background} errors |`;
    rule += '---:|---:|';
  }
  const rows = s.rates.map((rate) => {
    const tags = (sc: string) => `scenario:${sc},step:${rate}`;
    // successful requests per second of the hold: every request is in http_req_failed, so
    // count × (1 − failed rate) is exactly the number that did not fail
    const count = values(data, 'http_reqs', tags(main))?.count;
    const failed = values(data, 'http_req_failed', tags(main))?.rate;
    const ok = count === undefined || failed === undefined ? '—' : ((count * (1 - failed)) / s.holdSeconds).toFixed(1);
    const d = values(data, 'http_req_duration', tags(main));
    let row = `| ${rate} | ${ok} | ${ms(d?.['p(95)'])} | ${ms(d?.['p(99)'])} | ${pct(failed)} |`;
    if (background) {
      const b = values(data, 'http_req_duration', tags(background));
      row += ` ${ms(b?.['p(95)'])} | ${pct(values(data, 'http_req_failed', tags(background))?.rate)} |`;
    }
    return row;
  });
  return [head, rule, ...rows].join('\n');
}

export function overall(data: SummaryData): string {
  const dropped = data.metrics['dropped_iterations']?.values.count ?? 0;
  const vus = data.metrics['vus_max']?.values.max ?? 0;
  const failed = data.metrics['http_req_failed']?.values.rate;
  return [
    `- duration: ${(data.state.testRunDurationMs / 1000).toFixed(0)} s`,
    `- requests failed: ${pct(failed)}`,
    `- dropped iterations: ${dropped} (k6 had no free VU when an arrival was due)`,
    `- VUs allocated (max): ${vus}`,
  ].join('\n');
}
