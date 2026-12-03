package com.e2d.odin.application.oauth;

public record TokenPair(String accessToken, String refreshToken, long expiresInSeconds) {
}
