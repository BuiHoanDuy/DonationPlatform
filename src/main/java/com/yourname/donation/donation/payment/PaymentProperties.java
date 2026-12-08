package com.yourname.donation.donation.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.payment")
public record PaymentProperties(@DefaultValue("false") boolean mockEnabled, String mockSecret) {
}
