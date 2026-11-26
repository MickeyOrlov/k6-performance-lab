#!/usr/bin/env python3
"""Study 01 chart: three small multiples from the k6 summaries, one y-axis each.

  python3 -I scripts/chart-01.py   ->  studies/01-connection-pool/scaling.svg

Reads only k6's own numbers (handleSummary JSON, per-step sub-metrics); nothing is modelled.
Standard library only. Light and dark themes via prefers-color-scheme inside the SVG.
"""
import json
import math
import pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
RESULTS = ROOT / "studies/01-connection-pool/results"
OUT = ROOT / "studies/01-connection-pool/scaling.svg"
RATES = [25, 50, 75, 100, 150, 200, 300]
HOLD = 25  # seconds held at each step (k6/studies/01-connection-pool.ts)

# fixed categorical order, validated for colour-vision deficiency on both surfaces; every
# series also has its own marker shape, so identity never rests on colour alone
SERIES = [
    ("bug-pool-5", "payment in tx, pool 5", "s1", "circle"),
    ("bug-pool-20", "payment in tx, pool 20", "s2", "square"),
    ("fixed-pool-5", "payment after tx, pool 5", "s3", "triangle"),
]


def load(variant):
    metrics = json.loads((RESULTS / f"{variant}.json").read_text())["metrics"]

    def v(metric, scenario, rate):
        return metrics.get(f"{metric}{{scenario:{scenario},step:{rate}}}", {}).get("values", {})

    rows = []
    for r in RATES:
        count = v("http_reqs", "checkout", r).get("count", 0)
        failed = v("http_req_failed", "checkout", r).get("rate", 0)
        rows.append({
            "rate": r,
            "ok": count * (1 - failed) / HOLD,
            "checkout": v("http_req_duration", "checkout", r).get("p(95)"),
            "browse": v("http_req_duration", "browse", r).get("p(95)"),
        })
    return rows


W, H = 300, 240            # one panel
PAD_L, PAD_R, PAD_T, PAD_B = 52, 16, 34, 40
GAP = 28


def x_of(rate):
    return PAD_L + (rate / 300) * (W - PAD_L - PAD_R)


def lin(y, top):
    return PAD_T + (1 - y / top) * (H - PAD_T - PAD_B)


LOG_LO, LOG_HI = 1, 30000  # 1 ms .. 30 s


def log(ms):
    ms = max(ms, LOG_LO)
    f = (math.log10(ms) - math.log10(LOG_LO)) / (math.log10(LOG_HI) - math.log10(LOG_LO))
    return PAD_T + (1 - f) * (H - PAD_T - PAD_B)


def marker(shape, x, y, cls):
    if shape == "circle":
        return f'<circle class="{cls} m" cx="{x:.1f}" cy="{y:.1f}" r="4.5"/>'
    if shape == "square":
        return f'<rect class="{cls} m" x="{x - 4:.1f}" y="{y - 4:.1f}" width="8" height="8" rx="1.5"/>'
    return f'<path class="{cls} m" d="M{x:.1f},{y - 5:.1f} L{x + 5:.1f},{y + 4:.1f} L{x - 5:.1f},{y + 4:.1f} Z"/>'


def panel(index, title, data, key, scale, ticks, fmt, diagonal=False, labels=False):
    ox = index * (W + GAP)
    out = [f'<g transform="translate({ox},0)">',
           f'<text class="title" x="{PAD_L}" y="18">{title}</text>']
    for t in ticks:
        y = scale(t)
        out.append(f'<line class="grid" x1="{PAD_L}" x2="{W - PAD_R}" y1="{y:.1f}" y2="{y:.1f}"/>')
        out.append(f'<text class="tick" x="{PAD_L - 6}" y="{y + 3.5:.1f}" text-anchor="end">{fmt(t)}</text>')
    for r in RATES:
        out.append(f'<text class="tick" x="{x_of(r):.1f}" y="{H - PAD_B + 15}" text-anchor="middle">{r}</text>')
    out.append(f'<line class="axis" x1="{PAD_L}" x2="{W - PAD_R}" y1="{H - PAD_B}" y2="{H - PAD_B}"/>')
    out.append(f'<text class="label" x="{(PAD_L + W - PAD_R) / 2}" y="{H - 8}" text-anchor="middle">'
               'offered orders/s</text>')
    if diagonal:
        out.append(f'<line class="ideal" x1="{x_of(0)}" y1="{scale(0)}" x2="{x_of(300)}" y2="{scale(300)}"/>')
        out.append(f'<text class="tick" x="{x_of(12):.1f}" y="{scale(285):.1f}">dashed: every arrival served</text>')
    for variant, name, cls, shape in SERIES:
        rows = [row for row in data[variant] if row[key] is not None]
        pts = [(x_of(row["rate"]), scale(row[key])) for row in rows]
        path = " ".join(f"{'M' if i == 0 else 'L'}{x:.1f},{y:.1f}" for i, (x, y) in enumerate(pts))
        out.append(f'<path class="{cls} line" d="{path}"/>')
        for row, (x, y) in zip(rows, pts):
            out.append(f'<g>{marker(shape, x, y, cls)}<title>{name} · {row["rate"]}/s offered · '
                       f'{fmt(row[key])}</title></g>')
        if labels:
            x, y = pts[-1]
            out.append(f'<text class="direct" x="{x - 8:.1f}" y="{y - 9:.1f}" text-anchor="end">'
                       f'{fmt(rows[-1][key])}</text>')
    out.append("</g>")
    return out


def ms_label(v):
    return f"{v / 1000:g} s" if v >= 1000 else f"{v:.0f} ms"


def main():
    data = {variant: load(variant) for variant, *_ in SERIES}
    total_w = 3 * W + 2 * GAP
    height = H + 30
    legend_y = H + 14
    svg = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {total_w} {height}" '
           f'width="{total_w}" height="{height}" font-family="system-ui, -apple-system, Segoe UI, sans-serif">',
           """<style>
  :root { --bg:#fcfcfb; --ink:#0b0b0b; --ink2:#52514e; --grid:#e7e6e2; --s1:#2a78d6; --s2:#eb6834; --s3:#1baf7a; }
  @media (prefers-color-scheme: dark) {
    :root { --bg:#1a1a19; --ink:#f0efec; --ink2:#c3c2b7; --grid:#34332f; --s1:#3987e5; --s2:#d95926; --s3:#199e70; }
  }
  .bg { fill: var(--bg); }
  .title { fill: var(--ink); font-size: 13px; font-weight: 600; }
  .label, .tick { fill: var(--ink2); font-size: 10.5px; }
  .direct { fill: var(--ink); font-size: 10.5px; font-weight: 600; }
  .grid { stroke: var(--grid); stroke-width: 1; }
  .axis { stroke: var(--ink2); stroke-width: 1; }
  .ideal { stroke: var(--ink2); stroke-width: 1; stroke-dasharray: 3 4; }
  .line { fill: none; stroke-width: 2; stroke-linejoin: round; }
  .m { stroke: var(--bg); stroke-width: 2; }
  .s1.line { stroke: var(--s1); } .s1.m { fill: var(--s1); }
  .s2.line { stroke: var(--s2); } .s2.m { fill: var(--s2); }
  .s3.line { stroke: var(--s3); } .s3.m { fill: var(--s3); }
</style>""",
           f'<rect class="bg" width="{total_w}" height="{height}"/>']
    svg += panel(0, "Paid orders/s", data, "ok", lambda y: lin(y, 320), [0, 100, 200, 300],
                 lambda v: f"{v:.0f}", diagonal=True, labels=True)
    svg += panel(1, "Checkout p95 (log)", data, "checkout", log, [1, 10, 100, 1000, 10000], ms_label)
    svg += panel(2, "Catalogue p95, constant 50/s (log)", data, "browse", log, [1, 10, 100, 1000, 10000],
                 ms_label)
    x = PAD_L
    for variant, name, cls, shape in SERIES:
        svg.append(marker(shape, x, legend_y, cls))
        svg.append(f'<text class="label" x="{x + 10}" y="{legend_y + 3.5}">{name}</text>')
        x += 190
    svg.append("</svg>")
    OUT.write_text("\n".join(svg) + "\n")
    print(f"wrote {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
