// Quyên góp đồng thời vào một chiến dịch ACTIVE (profile dev: có cổng giả lập). Sau khi chạy, so raised_amount với tổng bút toán sổ cái.
// Chạy: k6 run -e BASE_URL=http://localhost:8080 -e CAMPAIGN_ID=<publicId> k6/concurrent-donation.js   (CHƯA được chạy thử)
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const CAMPAIGN = __ENV.CAMPAIGN_ID;
const JSON_HEADERS = { headers: { 'Content-Type': 'application/json' } };

export const options = {
  scenarios: { donate: { executor: 'constant-vus', vus: 50, duration: '30s' } },
  thresholds: { http_req_failed: ['rate<0.01'] },
};

export default function () {
  const created = http.post(`${BASE}/api/v1/campaigns/${CAMPAIGN}/donations`,
    JSON.stringify({ amount: 10000, anonymous: true, donorName: 'k6', donorEmail: 'k6@example.com' }), JSON_HEADERS);
  check(created, { 'tạo được quyên góp': (r) => r.status === 201 });
  const ref = created.json('transactionRef');
  const paid = http.post(`${BASE}/api/v1/payments/mock/simulate`, JSON.stringify({ ref, success: true }), JSON_HEADERS);
  check(paid, { 'thanh toán giả lập': (r) => r.status === 200 });
}
