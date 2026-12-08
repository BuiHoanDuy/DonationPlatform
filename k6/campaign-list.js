// Chạy: k6 run -e BASE_URL=http://localhost:8080 k6/campaign-list.js
// Mục tiêu (spec §5): p95 < 300ms ở >= 100 req/s trên một instance nhỏ. CHƯA được chạy thử (máy chưa cài k6).
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';

export const options = {
  scenarios: {
    list: { executor: 'constant-arrival-rate', rate: 100, timeUnit: '1s', duration: '60s', preAllocatedVUs: 50, maxVUs: 200 },
  },
  thresholds: { http_req_duration: ['p(95)<300'], http_req_failed: ['rate<0.01'] },
};

export default function () {
  const res = http.get(`${BASE}/api/v1/campaigns?sort=NEWEST&size=20`);
  check(res, { 'status 200': (r) => r.status === 200 });
}
