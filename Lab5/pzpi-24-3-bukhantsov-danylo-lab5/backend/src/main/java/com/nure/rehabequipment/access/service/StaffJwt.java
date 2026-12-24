package com.nure.rehabequipment.access.service;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Instant;
import java.util.*;

@Component
class StaffJwt {
    private static final String ISSUER = "rehab-equipment";
    private final SecretKey key;
    private final JwtParser parser;

    StaffJwt(@Value("${rehab.jwt.secret}") String secret, Clock clock) {
        key = secret.isBlank()
                ? Jwts.SIG.HS256.key().build()
                : Keys.hmacShaKeyFor(Base64.getDecoder().decode(secret));
        parser = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .clock(() -> Date.from(clock.instant()))
                .build();
    }

    String issue(long staffId, UUID session, List<String> roles, Instant now, Instant expires) {
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(Long.toString(staffId))
                .id(UUID.randomUUID().toString())
                .claim("sid", session.toString())
                .claim("roles", roles)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expires))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    boolean valid(String token) {
        try {
            return parser.parseSignedClaims(token).getPayload().getExpiration() != null;
        } catch (JwtException | IllegalArgumentException rejected) {
            return false;
        }
    }
}
