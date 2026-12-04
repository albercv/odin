package com.e2d.odin.adapter.web.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Fallos por minuto por clave (correo o prefijo de clave) y por IP, en memoria y acotado (shortcut: se pierde al
 * reiniciar). El del panel admite 5 por clave y 5 por IP; el de la página del conector, 5 y 30, porque tras el proxy
 * del panel varias personas pueden llegar con la misma IP.
 */
@Component
public class LoginRateLimiter {

    static final int MAX_KEYS = 10_000;
    private static final int MAX_ATTEMPTS = 5;
    private static final int CONNECTOR_MAX_PER_IP = 30;
    private static final int MAX_KEY_LENGTH = 254;
    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final Clock clock;
    private final int maxPerKey;
    private final int maxPerIp;
    private final Map<String, Deque<Instant>> attempts = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Deque<Instant>> eldest) {
            return size() > MAX_KEYS;
        }
    };

    @Autowired
    public LoginRateLimiter(Clock clock) {
        this(clock, MAX_ATTEMPTS, MAX_ATTEMPTS);
    }

    private LoginRateLimiter(Clock clock, int maxPerKey, int maxPerIp) {
        this.clock = clock;
        this.maxPerKey = maxPerKey;
        this.maxPerIp = maxPerIp;
    }

    /** El de la página de entrada del conector: 5 fallos por prefijo de clave y 30 por IP. */
    public static LoginRateLimiter forConnector(Clock clock) {
        return new LoginRateLimiter(clock, MAX_ATTEMPTS, CONNECTOR_MAX_PER_IP);
    }

    /** Rechaza si la clave o la IP acumulan sus fallos en la ventana; no apunta nada. */
    public synchronized void check(String key, String ip) {
        if (isFull(keyOf("key:", key), maxPerKey) || isFull(keyOf("ip:", ip), maxPerIp)) {
            throw new TooManyAttemptsException();
        }
    }

    public synchronized void recordFailure(String key, String ip) {
        window(keyOf("key:", key)).addLast(clock.instant());
        window(keyOf("ip:", ip)).addLast(clock.instant());
    }

    synchronized int trackedKeys() {
        return attempts.size();
    }

    private static String normalize(String value) {
        String text = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return text.length() > MAX_KEY_LENGTH ? text.substring(0, MAX_KEY_LENGTH) : text;
    }

    private static String keyOf(String prefix, String value) {
        return prefix + normalize(value);
    }

    private boolean isFull(String key, int max) {
        return window(key).size() >= max;
    }

    private Deque<Instant> window(String key) {
        Instant limit = clock.instant().minus(WINDOW);
        Deque<Instant> window = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!window.isEmpty() && window.peekFirst().isBefore(limit)) {
            window.pollFirst();
        }
        return window;
    }
}
