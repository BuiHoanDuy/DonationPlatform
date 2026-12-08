package com.yourname.donation.shared.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yourname.donation.shared.dto.ErrorResponse;
import com.yourname.donation.shared.exception.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giới hạn tần suất theo IP cho các endpoint dễ bị dò mật khẩu/spam (cửa sổ cố định 1 phút). Bộ đếm nằm trong bộ nhớ nên
 * chỉ đúng cho từng instance; khi chạy nhiều instance cần chuyển sang Redis/Bucket4j (xem docs/adr). Cùng với khóa tạm
 * tài khoản ở Identity (BR-ID-5), đây là lớp chặn thứ hai ở mức mạng.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MAX_TRACKED_KEYS = 50_000;

    private record Window(Instant start, int count) {
    }

    private final int limitPerMinute;
    private final Set<String> limitedPaths;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(int limitPerMinute, List<String> limitedPaths, ObjectMapper objectMapper, Clock clock) {
        this.limitPerMinute = limitPerMinute;
        this.limitedPaths = Set.copyOf(limitedPaths);
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !limitedPaths.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Instant now = clock.instant();
        if (windows.size() > MAX_TRACKED_KEYS) {
            windows.entrySet().removeIf(e -> e.getValue().start().plus(WINDOW).isBefore(now));      // chống phình bộ nhớ
        }
        String key = request.getRequestURI() + "|" + request.getRemoteAddr();
        Window window = windows.merge(key, new Window(now, 1), (old, fresh) ->
                old.start().plus(WINDOW).isAfter(now) ? new Window(old.start(), old.count() + 1) : fresh);
        if (window.count() > limitPerMinute) {
            long retryAfter = Math.max(1, Duration.between(now, window.start().plus(WINDOW)).toSeconds());
            response.setStatus(ErrorCode.RATE_LIMITED.httpStatus().value());
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(), new ErrorResponse(now, 429, ErrorCode.RATE_LIMITED.name(),
                    ErrorCode.RATE_LIMITED.defaultMessage(), request.getRequestURI(), MDC.get(RequestIdFilter.MDC_KEY), List.of()));
            return;
        }
        chain.doFilter(request, response);
    }
}
