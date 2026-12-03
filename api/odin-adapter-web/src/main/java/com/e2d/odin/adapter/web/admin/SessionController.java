package com.e2d.odin.adapter.web.admin;

import com.e2d.odin.adapter.web.dto.Requests;
import com.e2d.odin.adapter.web.dto.Responses;
import com.e2d.odin.adapter.web.security.ActorResolutionFilter;
import com.e2d.odin.adapter.web.security.ClientAddress;
import com.e2d.odin.adapter.web.security.CurrentActor;
import com.e2d.odin.adapter.web.security.LoginRateLimiter;
import com.e2d.odin.application.document.ReaderTokenStatus;
import com.e2d.odin.application.identity.DescribeAdmin;
import com.e2d.odin.application.identity.LogInAdmin;
import com.e2d.odin.application.identity.LogOutAdmin;
import com.e2d.odin.application.identity.NewSession;
import com.e2d.odin.application.organization.ListCompanies;
import com.e2d.odin.application.shared.InstallationSettings;
import com.e2d.odin.domain.identity.Actor;
import com.e2d.odin.domain.shared.UnauthorizedException;
import com.e2d.odin.domain.shared.ValidationException;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/admin")
public class SessionController {

    private final LogInAdmin logIn;
    private final LogOutAdmin logOut;
    private final LoginRateLimiter limiter;
    private final ListCompanies listCompanies;
    private final DescribeAdmin describeAdmin;
    private final InstallationSettings installation;
    private final ClientAddress addresses;
    private final boolean secureCookie;
    private final ReaderTokenStatus readerToken;

    public SessionController(LogInAdmin logIn, LogOutAdmin logOut, LoginRateLimiter limiter,
            ListCompanies listCompanies, DescribeAdmin describeAdmin, InstallationSettings installation,
            ClientAddress addresses, @Value("${odin.panel-origin:}") String panelOrigin,
            ReaderTokenStatus readerToken) {
        this.logIn = logIn;
        this.logOut = logOut;
        this.limiter = limiter;
        this.listCompanies = listCompanies;
        this.describeAdmin = describeAdmin;
        this.installation = installation;
        this.addresses = addresses;
        this.readerToken = readerToken;
        // el TLS termina antes del panel: el origen configurado dice si el panel se usa por https
        this.secureCookie = panelOrigin.strip().regionMatches(true, 0, "https://", 0, "https://".length());
    }

    @PostMapping("/session")
    public ResponseEntity<Responses.UserRef> login(@RequestBody Requests.Login request, HttpServletRequest http) {
        if (request.email() == null || request.email().isBlank() || request.password() == null
                || request.password().isEmpty()) {
            throw new ValidationException("Faltan el correo o la contraseña");
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String ip = addresses.of(http);
        limiter.check(email, ip);
        NewSession session = logInRecordingFailure(request, email, ip);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(session.token(), false).toString())
                .body(new Responses.UserRef(session.userId().value()));
    }

    private NewSession logInRecordingFailure(Requests.Login request, String email, String ip) {
        try {
            return logIn.execute(request.email(), request.password());
        } catch (UnauthorizedException e) {
            limiter.recordFailure(email, ip);
            throw e;
        }
    }

    @DeleteMapping("/session")
    @ApiResponse(responseCode = "204", description = "Sesión cerrada")
    public ResponseEntity<Void> logout(@RequestAttribute(CurrentActor.ATTRIBUTE) Actor actor,
            @CookieValue(name = ActorResolutionFilter.SESSION_COOKIE, required = false) String token) {
        logOut.execute(actor, token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", true).toString()).build();
    }

    @GetMapping("/me")
    public Responses.AdminMe me(@RequestAttribute(CurrentActor.ATTRIBUTE) Actor actor) {
        return Responses.AdminMe.from(actor, describeAdmin.execute(actor), listCompanies.execute(actor),
                installation.scannedDocumentsSupported(), readerToken.rejected());
    }

    private ResponseCookie cookie(String value, boolean expire) {
        return ResponseCookie.from(ActorResolutionFilter.SESSION_COOKIE, value).httpOnly(true).secure(secureCookie)
                .sameSite("Strict").path("/").maxAge(expire ? 0 : -1).build();
    }
}
