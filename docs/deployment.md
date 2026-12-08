# Triển khai

> Trạng thái: các file dưới đây đã viết nhưng **chưa được chạy thử trên máy chủ thật** (phần deploy lên VPS được hoãn). Hãy kiểm tra từng bước.

## Chuẩn bị VPS (Ubuntu 22.04/24.04)

1. Tạo user không phải root, bật firewall chỉ mở 22/80/443 (`ufw`), cài `fail2ban`.
2. Cài Docker + Compose plugin. Trỏ DNS (A record) của tên miền về IP VPS.
3. Sao chép `docker-compose.prod.yml`, `docker/nginx/default.conf`, `docker/prometheus/prometheus.yml` lên VPS; đổi `your-domain.example`.
4. Tạo `.env` (không commit): `POSTGRES_*`, `JWT_SECRET`, `ENCRYPTION_KEY`, `METRICS_TOKEN`, `PUBLIC_BASE_URL`, `GRAFANA_PASSWORD`, `APP_IMAGE`,
   SMTP (`SMTP_HOST`...), `ADMIN_EMAIL`/`ADMIN_PASSWORD` (chỉ cần lần đầu).
5. Cấp chứng chỉ Let's Encrypt (Certbot, tự gia hạn), rồi `docker compose -f docker-compose.prod.yml --env-file .env up -d`.
6. Kiểm tra `https://<tên-miền>/actuator/health` trả `UP`; `/actuator/prometheus` phải trả 404 từ Internet.

## Image và CI

CI (`.github/workflows/ci.yml`): build + toàn bộ test + kiểm tra độ phủ ≥ 70% + build image + quét Trivy. Khi sẵn sàng deploy: thêm `cd.yml` đẩy image lên GHCR
(tag sha + semver), SSH vào VPS chạy `docker compose pull && up -d`, smoke test `/actuator/health`, rollback về tag trước nếu lỗi.

## Sao lưu

Sao lưu hằng ngày bằng cron, và **thử khôi phục định kỳ**:

```bash
docker compose -f docker-compose.prod.yml exec -T postgres pg_dump -U "$POSTGRES_USER" -Fc "$POSTGRES_DB" > backup-$(date +%F).dump
# khôi phục vào DB trống: pg_restore -U <user> -d <db> --clean backup-YYYY-MM-DD.dump
```

Cũng cần sao lưu volume `uploads` (tệp chứng từ). Đẩy bản sao ra nơi khác (S3/Backblaze).

## Vận hành

- Log JSON có cấu trúc ở profile `prod` (`logging.structured.format.console: ecs`), kèm `requestId`; Docker xoay vòng log.
- Metrics: `donation_success_total`, `donation_amount_vnd_total`, `outbox_pending`, `outbox_failed`, cùng JVM/HTTP. Gợi ý cảnh báo ở `docker/prometheus/prometheus.yml`.
- Job định kỳ (ShedLock): vòng đời chiến dịch (mỗi giờ), hết hạn quyên góp (5 phút), Outbox (5 giây), nhắc lịch tình nguyện (mỗi giờ),
  đối soát sổ cái (02:00), dọn token (03:15). Dòng `LỆCH SỔ CÁI` ở mức ERROR là cảnh báo nghiêm trọng.
