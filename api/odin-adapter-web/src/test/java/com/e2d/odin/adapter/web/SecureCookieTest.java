package com.e2d.odin.adapter.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.e2d.odin.application.fake.People;
import com.e2d.odin.domain.identity.Role;
import com.e2d.odin.domain.shared.UserId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

/** Con el panel publicado por https, la cookie de sesión solo viaja cifrada. */
@TestPropertySource(properties = "odin.panel-origin=" + SecureCookieTest.HTTPS_PANEL)
class SecureCookieTest extends WebTestSupport {

    static final String HTTPS_PANEL = "https://odin.ejemplo.test";

    @Test
    void loginAndLogoutCookiesAreSecure() throws Exception {
        String email = "segura@e.test";
        People.groupAdmin(w.users, new UserId(UUID.randomUUID()), "Sara", Optional.of(email), true,
                Optional.of(w.passwords.hash("clave-muy-larga-1")));
        // el origen https se acepta: la propiedad de esta prueba es la que manda
        mvc.perform(post("/v1/admin/session").header(HttpHeaders.ORIGIN, HTTPS_PANEL)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"clave-muy-larga-1\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Secure")));
        mvc.perform(delete("/v1/admin/session").cookie(adminCookie(Role.GROUP_ADMIN, Optional.empty()))
                .header(HttpHeaders.ORIGIN, HTTPS_PANEL))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Secure")));
    }
}
