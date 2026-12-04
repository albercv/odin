package com.e2d.odin.application.oauth;

import com.e2d.odin.application.port.TokenGenerator;

/** Formatos de los valores OAuth: el guion tras «odin» impide confundirlos con una clave de trabajador. */
public final class OAuthTokens {

    public static final String ACCESS = "odin-at_";
    public static final String REFRESH = "odin-rt_";
    public static final String CODE = "odin-code_";
    private static final int SECRET_BYTES = 32;

    private OAuthTokens() {
    }

    static String newToken(String start, TokenGenerator tokens) {
        return start + tokens.randomToken(SECRET_BYTES);
    }

    static boolean hasFormat(String value, String start) {
        return value != null && value.startsWith(start) && value.length() > start.length();
    }
}
