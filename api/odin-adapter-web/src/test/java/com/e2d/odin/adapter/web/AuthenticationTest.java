package com.e2d.odin.adapter.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.e2d.odin.application.fake.People;
import com.e2d.odin.domain.identity.Role;
import com.e2d.odin.domain.shared.UserId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class AuthenticationTest extends WebTestSupport {

    @Test
    void workerKeyCannotCallAdmin() throws Exception {
        String key = workerKey(newCompany());
        mvc.perform(get("/v1/admin/me").header(HttpHeaders.AUTHORIZATION, key)).andExpect(status().isUnauthorized());
    }

    @Test
    void sessionCannotCallWorkerRoutes() throws Exception {
        var cookie = adminCookie(Role.GROUP_ADMIN, Optional.empty());
        mvc.perform(get("/v1/me").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void missingCredentialsIs401() throws Exception {
        mvc.perform(get("/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/admin/companies")).andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/similar-cases").contentType(MediaType.APPLICATION_JSON)
                .content("{\"queries\":[\"x\"]}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer odin_xxxxxxxx_nope"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/v1/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
    }

    @Test
    void foreignOriginIs403() throws Exception {
        var cookie = adminCookie(Role.GROUP_ADMIN, Optional.empty());
        String body = "{\"name\":\"Nueva\",\"code\":\"NUE\"}";
        mvc.perform(post("/v1/admin/companies").cookie(cookie).header(HttpHeaders.ORIGIN, "http://evil.test")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/v1/admin/companies").cookie(cookie).header(HttpHeaders.ORIGIN, PANEL)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
    }

    @Test
    void cookieFlags() throws Exception {
        String email = "flags@e.test";
        savedAdmin(email);
        mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON)
                .content(login(email))).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("odin_session=")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Strict")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, not(containsString("Secure"))));
    }

    @Test
    void loginThenMeThenLogout() throws Exception {
        String email = "flow@e.test";
        savedAdmin(email);
        var result = mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON)
                .content(login(email))).andReturn();
        var cookie = result.getResponse().getCookie("odin_session");
        mvc.perform(get("/v1/admin/me").cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("GROUP_ADMIN"));
        mvc.perform(delete("/v1/admin/session").cookie(cookie)).andExpect(status().isNoContent());
        mvc.perform(get("/v1/admin/me").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIs401WithoutHints() throws Exception {
        savedAdmin("wrong@e.test");
        mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"wrong@e.test\",\"password\":\"otra-clave-larga\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.detail", not(containsString("wrong@e.test"))));
    }

    @Test
    void sixthFailedLoginIs429() throws Exception {
        String body = "{\"email\":\"limit@e.test\",\"password\":\"mala-clave-larga\"}";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void successfulLoginsDoNotConsumeAttempts() throws Exception {
        savedAdmin("many@e.test");
        String body = "{\"email\":\"many@e.test\",\"password\":\"clave-muy-larga-1\"}";
        for (int i = 0; i < 6; i++) {
            mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void successAfterFailuresStillWorksBelowTheLimit() throws Exception {
        savedAdmin("some@e.test");
        String bad = "{\"email\":\"some@e.test\",\"password\":\"mala-clave-larga\"}";
        for (int i = 0; i < 4; i++) {
            mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON).content(bad))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"some@e.test\",\"password\":\"clave-muy-larga-1\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void recoverAdminIsPublicAndNeedsToken() throws Exception {
        savedAdmin("recover@e.test");
        String email = "recover@e.test";
        mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupToken\":\"otro\",\"newPassword\":\"clave-nueva-1234\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Código de instalación no válido"));
        mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupToken\":\"setup-secret\",\"newPassword\":\"clave-nueva-1234\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupToken\":\"setup-secret\",\"email\":\"nadie@e.test\","
                        + "\"newPassword\":\"clave-nueva-1234\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No hay ningún administrador del grupo con ese correo"));
        mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"setupToken\":\"setup-secret\",\"email\":\"" + email + "\","
                        + "\"newPassword\":\"clave-nueva-1234\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/v1/admin/session").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"clave-nueva-1234\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void sixthFailedRecoverIs429() throws Exception {
        String body = "{\"setupToken\":\"otro\",\"newPassword\":\"clave-nueva-1234\"}";
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void setupRoutesThroughTheProxyAre404AndCountNothing() throws Exception {
        String setup = "{\"setupToken\":\"otro\",\"groupName\":\"Grupo\",\"adminName\":\"Ana\","
                + "\"adminEmail\":\"ana@e.test\",\"password\":\"clave-muy-larga-1\"}";
        mvc.perform(post("/v1/setup").header("X-Forwarded-For", "203.0.113.7")
                .contentType(MediaType.APPLICATION_JSON).content(setup)).andExpect(status().isNotFound());
        String recover = "{\"setupToken\":\"otro\",\"newPassword\":\"clave-nueva-1234\"}";
        for (int i = 0; i < 6; i++) {
            mvc.perform(post("/v1/setup/admin-password").header("X-Forwarded-For", "203.0.113.7")
                    .contentType(MediaType.APPLICATION_JSON).content(recover)).andExpect(status().isNotFound());
        }
        mvc.perform(post("/v1/setup/admin-password").contentType(MediaType.APPLICATION_JSON).content(recover))
                .andExpect(status().isForbidden());
    }

    private void savedAdmin(String email) {
        People.groupAdmin(w.users, new UserId(UUID.randomUUID()), "Gema", Optional.of(email), true,
                Optional.of(w.passwords.hash("clave-muy-larga-1")));
    }

    private static String login(String email) {
        return "{\"email\":\"" + email + "\",\"password\":\"clave-muy-larga-1\"}";
    }
}
