package com.nure.rehabequipment.access.controller;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.access.service.SessionService;
import com.nure.rehabequipment.shared.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final SessionService sessions;

    public AuthController(SessionService sessions) {
        this.sessions = sessions;
    }

    @PostMapping("/auth/tokens")
    public ResponseEntity<TokenPair> login(
            @Valid @RequestBody Login body, HttpServletRequest request) {
        sessions.rateLimit(request.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(sessions.login(body));
    }

    @PostMapping("/auth/refresh")
    public ResponseEntity<TokenPair> refresh(
            @Valid @RequestBody Refresh body, HttpServletRequest request) {
        sessions.rateLimit(request.getRemoteAddr());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(sessions.refresh(body).orElseThrow(ApiException::unauthenticated));
    }

    @DeleteMapping("/auth/tokens/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout() {
        var actor = People.current();
        if (actor.device()) throw ApiException.denied();
        sessions.revoke(actor.sessionId());
    }

    @PutMapping("/staff-accounts/{id}/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@PathVariable long id, @Valid @RequestBody PasswordChange body) {
        sessions.password(id, body);
    }
}
