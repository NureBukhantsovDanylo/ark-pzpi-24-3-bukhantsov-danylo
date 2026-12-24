package com.nure.rehabequipment.access.service;

import com.nure.rehabequipment.shared.*;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.springframework.context.annotation.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.*;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        var encoder =
                new DelegatingPasswordEncoder(
                        "pbkdf2",
                        Map.of("pbkdf2", Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()));
        encoder.setDefaultPasswordEncoderForMatches(
                PasswordEncoderFactories.createDelegatingPasswordEncoder());
        return encoder;
    }

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, SessionService sessions, JsonMapper json)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        a ->
                                a.requestMatchers(
                                                org.springframework.http.HttpMethod.POST,
                                                "/api/v1/auth/tokens",
                                                "/api/v1/auth/refresh")
                                        .permitAll()
                                        .requestMatchers(
                                                "/actuator/health/liveness",
                                                "/actuator/health/readiness")
                                        .permitAll()
                                        .requestMatchers(
                                                "/v3/api-docs",
                                                "/v3/api-docs.yaml",
                                                "/v3/api-docs/**",
                                                "/swagger-ui.html",
                                                "/swagger-ui/**")
                                        .hasAuthority("inventory.read")
                                        .requestMatchers(
                                                "/actuator/metrics", "/actuator/metrics/**")
                                        .hasAuthority("access.manage")
                                        .requestMatchers("/ws/readiness")
                                        .hasAuthority("inventory.read")
                                        .anyRequest()
                                        .authenticated())
                .exceptionHandling(
                        e ->
                                e.authenticationEntryPoint(
                                                (req, res, ex) ->
                                                        write(
                                                                res,
                                                                req,
                                                                json,
                                                                ApiException.unauthenticated()))
                                        .accessDeniedHandler(
                                                (req, res, ex) ->
                                                        write(
                                                                res,
                                                                req,
                                                                json,
                                                                ApiException.denied())));
        http.addFilterBefore(
                new OncePerRequestFilter() {
                    @Override
                    protected void doFilterInternal(
                            HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                            throws ServletException, IOException {
                        String auth = req.getHeader("Authorization"),
                                device = req.getHeader("X-Device-Key");
                        if (auth == null && req.getRequestURI().equals("/ws/readiness")) {
                            var token = readinessBearer(null, req.getHeader("Sec-WebSocket-Protocol"));
                            if (token != null) auth = "Bearer " + token;
                        }
                        if (auth != null || device != null) {
                            boolean hardware = device != null;
                            if ((hardware && auth != null)
                                    || (!hardware && !auth.startsWith("Bearer "))) {
                                write(res, req, json, ApiException.unauthenticated());
                                return;
                            }
                            var identity =
                                    sessions.authenticate(
                                            hardware ? device : auth.substring(7), hardware);
                            if (identity.isEmpty()) {
                                write(res, req, json, ApiException.unauthenticated());
                                return;
                            }
                            var actor = identity.get();
                            SecurityContextHolder.getContext()
                                    .setAuthentication(
                                            UsernamePasswordAuthenticationToken.authenticated(
                                                    actor,
                                                    null,
                                                    actor.permissions().stream()
                                                            .map(SimpleGrantedAuthority::new)
                                                            .toList()));
                        }
                        chain.doFilter(req, res);
                    }
                },
                AnonymousAuthenticationFilter.class);
        return http.build();
    }

    public static String readinessBearer(String authorization, String protocols) {
        if (authorization != null)
            return authorization.startsWith("Bearer ") ? authorization.substring(7) : null;
        if (protocols == null) return null;
        return Arrays.stream(protocols.split(","))
                .map(String::strip)
                .filter(s -> s.startsWith("jwt."))
                .findFirst().map(s -> s.substring(4)).orElse(null);
    }

    private static void write(
            HttpServletResponse res, HttpServletRequest req, JsonMapper json, ApiException e)
            throws IOException {
        res.setStatus(e.status.value());
        res.setContentType("application/problem+json");
        if (e.status.value() == 401) res.setHeader("WWW-Authenticate", "Bearer");
        res.getWriter().write(json.writeValueAsString(Problems.problem(e, req.getRequestURI())));
    }
}
