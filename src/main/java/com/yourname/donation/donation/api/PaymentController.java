package com.yourname.donation.donation.api;

import com.yourname.donation.donation.api.DonationRequests.SimulateRequest;
import com.yourname.donation.donation.application.DonationQueryService;
import com.yourname.donation.donation.application.DonationViews.MockCheckout;
import com.yourname.donation.donation.application.PaymentCallbackService;
import com.yourname.donation.donation.payment.PaymentGatewayFactory;
import com.yourname.donation.donation.PaymentMethod;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments", description = "Webhook từ cổng thanh toán (DN-03, DN-04) và công cụ cổng giả lập")
public class PaymentController {

    private final PaymentCallbackService callbacks;
    private final DonationQueryService queries;
    private final PaymentGatewayFactory gateways;

    public PaymentController(PaymentCallbackService callbacks, DonationQueryService queries, PaymentGatewayFactory gateways) {
        this.callbacks = callbacks;
        this.queries = queries;
        this.gateways = gateways;
    }

    @PostMapping("/{gateway}/callback")
    @Operation(summary = "Webhook: cổng thanh toán báo kết quả. Xác thực bằng chữ ký HMAC trong trường signature; xử lý lặp an toàn")
    public Map<String, String> callback(@PathVariable String gateway, @RequestBody Map<String, String> params) {
        return Map.of("result", callbacks.handle(gateway, params, params.get("signature")).name());
    }

    @GetMapping("/mock/checkout")
    @Operation(summary = "Trang thanh toán giả lập (chỉ khi cổng giả lập được bật)")
    public MockCheckout mockCheckout(@RequestParam String ref) {
        gateways.get(PaymentMethod.MOCK_GATEWAY);
        return queries.mockCheckout(ref);
    }

    @PostMapping("/mock/simulate")
    @Operation(summary = "Dev: giả lập thanh toán thành công/thất bại (chỉ khi cổng giả lập được bật)")
    public Map<String, String> simulate(@Valid @RequestBody SimulateRequest request) {
        return Map.of("result", callbacks.simulateMock(request.ref(), request.success()).name());
    }
}
