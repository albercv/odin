package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.OAuthSettings;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deja en el log las vueltas rechazadas, sin consulta ni fragmento (pueden llevar state o códigos), para que quien
 * administra vea qué envía la IA.
 */
final class RejectedRedirects {

    private static final Logger LOG = LoggerFactory.getLogger(RejectedRedirects.class);
    private static final int MAX_URIS = 6;
    private static final int MAX_LENGTH = 200;

    private RejectedRedirects() {
    }

    static void log(String phase, List<String> uris, OAuthSettings settings) {
        List<String> rejected = describe(uris, settings);
        if (!rejected.isEmpty()) {
            LOG.warn("Conector OAuth: dirección de vuelta no permitida en {}: {}", phase, rejected);
        }
    }

    static List<String> describe(List<String> uris, OAuthSettings settings) {
        if (uris == null) {
            return List.of();
        }
        return uris.stream().filter(u -> !settings.allowsRedirect(u)).limit(MAX_URIS).map(RejectedRedirects::clean)
                .toList();
    }

    private static String clean(String uri) {
        String text;
        try {
            URI parsed = URI.create(uri == null ? "" : uri.replaceAll("\\p{Cntrl}", "").strip());
            if (parsed.getScheme() == null || parsed.getRawAuthority() == null) {
                return "(no válida)";
            }
            text = parsed.getScheme() + "://" + parsed.getRawAuthority()
                    + (parsed.getRawPath() == null ? "" : parsed.getRawPath());
        } catch (IllegalArgumentException e) {
            return "(no válida)";
        }
        return text.substring(0, Math.min(text.length(), MAX_LENGTH));
    }
}
