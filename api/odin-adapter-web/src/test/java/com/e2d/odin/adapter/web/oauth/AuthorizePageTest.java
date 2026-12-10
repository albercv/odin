package com.e2d.odin.adapter.web.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.Test;

class AuthorizePageTest {

    private static AuthorizeParams params(String redirect) {
        return new AuthorizeParams("code", "odin-client-x", redirect, "desafio", "S256", "estado", null);
    }

    @Test
    void namesChatGpt() {
        ResponseEntity<String> page = AuthorizePage.form(HttpStatus.OK,
                params("https://chatgpt.com/connector_platform_oauth_redirect"), null);
        assertThat(page.getBody()).contains("Vas a conectar Odín con <strong>ChatGPT</strong>");
        assertThat(page.getHeaders().getFirst("Content-Security-Policy"))
                .contains("form-action 'self' https://chatgpt.com;");
    }

    @Test
    void unknownRedirectShowsItsHost() {
        ResponseEntity<String> page = AuthorizePage.form(HttpStatus.OK, params("https://ia.ejemplo.test/vuelta"), null);
        assertThat(page.getBody()).contains("Vas a conectar Odín con <strong>ia.ejemplo.test</strong>");
    }
}
