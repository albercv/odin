package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.KnownAssistants;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.util.HtmlUtils;

/** La página donde el trabajador pega su clave. Todo lo que viene de la petición sale escapado. */
final class AuthorizePage {

    private static final String LAYOUT = """
            <!doctype html>
            <html lang="es">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Conectar Odín</title>
            <style>
            body{font-family:system-ui,sans-serif;max-width:28rem;margin:3rem auto;padding:0 1rem;color:#1f2937}
            label{display:block;margin:1rem 0 .25rem;font-weight:600}
            input{width:100%%;padding:.5rem;box-sizing:border-box}
            button{margin-top:1rem;padding:.5rem 1rem}
            .error{color:#b91c1c}
            </style>
            </head>
            <body>
            <h1>Conectar Odín</h1>
            %s
            </body>
            </html>
            """;

    private static final String FORM = """
            <p>Vas a conectar Odín con <strong>%s</strong>.</p>
            <p>Pega tu clave de acceso personal. Tu IA no la verá: recibe un permiso propio, que deja de valer si se \
            revoca la clave en el panel.</p>
            %s
            <form method="post" action="/oauth/authorize">
            %s
            <label for="access_key">Clave de acceso</label>
            <input id="access_key" name="access_key" type="password" autocomplete="off" required autofocus>
            <button type="submit">Conectar</button>
            </form>
            """;

    private AuthorizePage() {
    }

    static ResponseEntity<String> form(HttpStatus status, AuthorizeParams params, String error) {
        String hidden = params.hiddenFields().entrySet().stream()
                .map(f -> "<input type=\"hidden\" name=\"" + escape(f.getKey()) + "\" value=\"" + escape(f.getValue())
                        + "\">")
                .collect(Collectors.joining("\n"));
        String message = error == null ? "" : "<p class=\"error\" role=\"alert\">" + escape(error) + "</p>";
        URI redirect = URI.create(params.redirectUri());
        String assistant = KnownAssistants.nameFor(params.redirectUri()).orElse(redirect.getHost());
        String body = FORM.formatted(escape(assistant), message, hidden);
        return html(status, "'self' " + redirect.getScheme() + "://" + redirect.getRawAuthority(), body);
    }

    /** Sin una vuelta permitida no se redirige a ningún sitio ni se repite nada de la petición. */
    static ResponseEntity<String> invalid() {
        return html(HttpStatus.BAD_REQUEST, "'none'", "<p class=\"error\" role=\"alert\">Esta petición de conexión no "
                + "es válida. Vuelve a añadir el conector desde tu IA.</p>");
    }

    private static ResponseEntity<String> html(HttpStatus status, String formAction, String body) {
        return ResponseEntity.status(status).headers(headers(formAction)).body(LAYOUT.formatted(body));
    }

    static HttpHeaders headers(String formAction) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8));
        headers.setCacheControl(CacheControl.noStore());
        headers.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; form-action "
                + formAction + "; frame-ancestors 'none'");
        headers.set("X-Frame-Options", "DENY");
        headers.set("Referrer-Policy", "no-referrer");
        return headers;
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, StandardCharsets.UTF_8.name());
    }
}
