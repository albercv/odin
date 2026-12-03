package com.e2d.odin.adapter.web.setup;

import com.e2d.odin.adapter.web.dto.Requests;
import com.e2d.odin.adapter.web.dto.Responses;
import com.e2d.odin.adapter.web.security.ClientAddress;
import com.e2d.odin.adapter.web.security.LoginRateLimiter;
import com.e2d.odin.application.identity.RecoverGroupAdmin;
import com.e2d.odin.application.identity.SetUpInstallation;
import com.e2d.odin.domain.shared.ForbiddenException;
import com.e2d.odin.domain.shared.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SetupController {

    private final SetUpInstallation setUp;
    private final RecoverGroupAdmin recoverGroupAdmin;
    private final LoginRateLimiter limiter;
    private final ClientAddress addresses;

    public SetupController(SetUpInstallation setUp, RecoverGroupAdmin recoverGroupAdmin, LoginRateLimiter limiter,
            ClientAddress addresses) {
        this.setUp = setUp;
        this.recoverGroupAdmin = recoverGroupAdmin;
        this.limiter = limiter;
        this.addresses = addresses;
    }

    @PostMapping("/v1/setup")
    @ResponseStatus(HttpStatus.CREATED)
    public Responses.UserRef setup(@RequestBody Requests.Setup request, HttpServletRequest http) {
        requireDirect(http);
        return new Responses.UserRef(setUp.execute(request.setupToken(), request.groupName(), request.adminName(),
                request.adminEmail(), request.password()).value());
    }

    @PostMapping("/v1/setup/admin-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recoverAdmin(@RequestBody Requests.RecoverAdmin request, HttpServletRequest http) {
        requireDirect(http);
        String ip = addresses.of(http);
        limiter.check("setup", ip);
        try {
            recoverGroupAdmin.execute(request.setupToken(), Optional.ofNullable(request.email()), request.newPassword());
        } catch (ForbiddenException e) {
            limiter.recordFailure("setup", ip);
            throw e;
        }
    }

    /** Solo desde el propio equipo: lo que pasa por el proxy del panel trae X-Forwarded-For y no existe. */
    private static void requireDirect(HttpServletRequest http) {
        if (ClientAddress.isForwarded(http)) {
            throw new NotFoundException("No encontrado");
        }
    }
}
