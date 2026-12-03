package com.e2d.odin.adapter.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.e2d.odin.domain.identity.Role;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** El panel avisa al administrador cuando el lector OCR rechaza el secreto de la instalación (encargo 38). */
class ReaderTokenWarningTest extends WebTestSupport {

    @Test
    void meSaysWhetherTheReaderRejectsTheToken() throws Exception {
        var cookie = adminCookie(Role.GROUP_ADMIN, Optional.empty());
        mvc.perform(get("/v1/admin/me").cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$.readerRejectsToken").value(false));
        w.readerToken.update(true);
        try {
            mvc.perform(get("/v1/admin/me").cookie(cookie)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.readerRejectsToken").value(true));
        } finally {
            w.readerToken.update(false);
        }
    }
}
