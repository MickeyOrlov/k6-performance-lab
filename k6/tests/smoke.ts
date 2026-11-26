// Smoke: does every endpoint answer correctly under a trickle of traffic? Run it before any
// study — a study on a broken build measures the breakage.
import { sleep } from 'k6';
import { Options } from 'k6/options';
import { getProduct, placeOrder, randomBasket, randomProductId } from '../lib/shop.ts';

export const options: Options = {
  vus: 2,
  duration: '15s',
  thresholds: {
    checks: ['rate==1'],
    http_req_failed: ['rate==0'],
    'http_req_duration{name:GET /products/{id}}': ['p(95)<200'],
    'http_req_duration{name:POST /orders}': ['p(95)<1000'],
  },
};

export default function (): void {
  getProduct(randomProductId());
  placeOrder(randomBasket());
  sleep(1);
}
