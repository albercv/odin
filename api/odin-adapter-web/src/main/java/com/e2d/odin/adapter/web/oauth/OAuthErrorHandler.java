package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.OAuthError;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Los errores del registro y del canje van en el formato de RFC 6749 §5.2, no en RFC 9457. */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {OAuthRegisterController.class, OAuthTokenController.class})
public class OAuthErrorHandler {

    @ExceptionHandler(OAuthError.class)
    ResponseEntity<Map<String, String>> oauth(OAuthError error) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(Map.of("error", error.error(), "error_description", error.description()));
    }
}
