-- V8: đánh dấu đã gửi nhắc lịch tình nguyện (VL-10) để mỗi đơn chỉ được nhắc một lần
ALTER TABLE volunteer_registrations ADD COLUMN reminded_at TIMESTAMPTZ;
