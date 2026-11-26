// The shop's API as k6 calls it. Every request carries a fixed `name` tag, so metrics group by
// endpoint and not by URL: /products/17 and /products/912 are one time series, not a thousand.
import http, { RefinedResponse, ResponseType } from 'k6/http';
import { check } from 'k6';

export const BASE_URL: string = __ENV.BASE_URL || 'http://localhost:8080';

export const PRODUCT_COUNT = 1000;

export interface OrderLine {
  productId: number;
  quantity: number;
}

const json = { 'Content-Type': 'application/json' };

export function getProduct(id: number): RefinedResponse<ResponseType> {
  const res = http.get(`${BASE_URL}/products/${id}`, { tags: { name: 'GET /products/{id}' } });
  check(res, { 'product: 200': (r) => r.status === 200 });
  return res;
}

export function placeOrder(lines: OrderLine[]): RefinedResponse<ResponseType> {
  const res = http.post(`${BASE_URL}/orders`, JSON.stringify({ items: lines }), {
    headers: json,
    tags: { name: 'POST /orders' },
  });
  check(res, {
    'order: 201': (r) => r.status === 201,
    'order: paid': (r) => r.status === 201 && r.json('status') === 'PAID',
  });
  return res;
}

/** A product id from the seeded catalogue (1..PRODUCT_COUNT). */
export function randomProductId(): number {
  return 1 + Math.floor(Math.random() * PRODUCT_COUNT);
}

/** One to three distinct products, one or two of each — a basket, not a single-row hot spot. */
export function randomBasket(): OrderLine[] {
  const size = 1 + Math.floor(Math.random() * 3);
  const ids = new Set<number>();
  while (ids.size < size) ids.add(randomProductId());
  return [...ids].map((productId) => ({ productId, quantity: 1 + Math.floor(Math.random() * 2) }));
}
