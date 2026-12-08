package com.yourname.donation.identity.application;

public record TokenPair(String accessToken, String refreshToken, long expiresInSeconds) {
}
