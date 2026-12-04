package com.e2d.odin.bootstrap;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Marker;
import org.slf4j.helpers.MessageFormatter;

/**
 * PDFBox repite «Using fallback font …» por cada página y tapa el registro (encargo 39): cada aviso distinto sale la
 * primera vez y sus repeticiones se cortan. No cambia ningún nivel, no toca otro mensaje y nunca oculta un error.
 */
public class FallbackFontLogFilter extends TurboFilter {

    static final int MAX_MESSAGES = 1_000;
    private static final String PREFIX = "Using fallback font";

    private final Set<String> seen = ConcurrentHashMap.newKeySet();

    @Override
    public FilterReply decide(Marker marker, Logger logger, Level level, String format, Object[] params, Throwable t) {
        if (!Level.WARN.equals(level) || format == null || !format.startsWith(PREFIX)) {
            return FilterReply.NEUTRAL;
        }
        String message = MessageFormatter.arrayFormat(format, params).getMessage();
        if (seen.contains(message)) {
            return FilterReply.DENY;
        }
        // pasado el tope, los nuevos salen sin recordarlos: la memoria queda acotada y nada se corta sin haberlo visto
        if (seen.size() < MAX_MESSAGES) {
            seen.add(message);
        }
        return FilterReply.NEUTRAL;
    }
}
