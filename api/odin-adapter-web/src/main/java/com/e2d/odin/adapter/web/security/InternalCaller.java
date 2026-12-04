package com.e2d.odin.adapter.web.security;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * El MCP remoto, que llama a la API por la red interna con el secreto {@code ODIN_MCP_INTERNAL_TOKEN}. Sin secreto
 * configurado no hay llamada interna posible, y una petición que trae {@code X-Forwarded-For} ha pasado por el proxy
 * del panel, así que tampoco lo es.
 */
@Component
public class InternalCaller {

    public static final String SECRET_HEADER = "X-Odin-Internal";
    public static final String GRANT_HEADER = "X-Odin-Grant";

    private final byte[] secret;

    public InternalCaller(@Value("${odin.mcp-internal-token:}") String secret) {
        this.secret = secret.strip().getBytes(StandardCharsets.UTF_8);
    }

    public boolean accepts(HttpServletRequest request) {
        String given = request.getHeader(SECRET_HEADER);
        return secret.length > 0 && given != null && !ClientAddress.isForwarded(request)
                && MessageDigest.isEqual(secret, given.getBytes(StandardCharsets.UTF_8));
    }
}
