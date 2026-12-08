package com.yourname.donation.donation.payment;

import com.yourname.donation.donation.PaymentMethod;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Chọn cổng theo phương thức thanh toán; cổng chưa cài đặt hoặc bị tắt thì báo PAYMENT_METHOD_NOT_SUPPORTED. */
@Component
public class PaymentGatewayFactory {

    private final Map<PaymentMethod, PaymentGateway> gateways = new EnumMap<>(PaymentMethod.class);

    public PaymentGatewayFactory(List<PaymentGateway> available) {
        available.stream().filter(PaymentGateway::enabled).forEach(gateway -> gateways.put(gateway.supports(), gateway));
    }

    public PaymentGateway get(PaymentMethod method) {
        PaymentGateway gateway = method == null ? null : gateways.get(method);
        if (gateway == null) {
            throw new BusinessException(ErrorCode.PAYMENT_METHOD_NOT_SUPPORTED);
        }
        return gateway;
    }
}
