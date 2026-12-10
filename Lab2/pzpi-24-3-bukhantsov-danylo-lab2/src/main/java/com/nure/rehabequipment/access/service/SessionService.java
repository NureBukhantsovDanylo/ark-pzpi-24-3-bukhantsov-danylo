package com.nure.rehabequipment.access.service;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.access.repository.StaffAccountRepository;
import com.nure.rehabequipment.shared.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
public class SessionService {
    private final JdbcClient db;
    private final StaffAccountRepository staff;
    private final PasswordEncoder passwords;
    private final Clock clock;
    private final Locks locks;
    private final String dummyHash;

    public SessionService(
            JdbcClient db,
            StaffAccountRepository staff,
            PasswordEncoder passwords,
            Clock clock,
            Locks locks) {
        this.db = db;
        this.staff = staff;
        this.passwords = passwords;
        this.clock = clock;
        this.locks = locks;
        dummyHash = passwords.encode(Secrets.generate());
    }

    public static String username(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public TokenPair login(Login input) {
        var account = staff.findByUsername(username(input.username()));
        if (account.isEmpty()) {
            passwords.matches(input.password(), dummyHash);
            throw ApiException.unauthenticated();
        }
        var user = locks.edit(StaffAccount.class, account.get().getId());
        if (!passwords.matches(input.password(), user.getPasswordHash())
                || user.getDeactivatedAt() != null) throw ApiException.unauthenticated();
        UUID family = UUID.randomUUID();
        db.sql("insert into auth_sessions(id,staff_id) values (?,?)")
                .param(family)
                .param(user.getId())
                .update();
        return issue(family);
    }

    private TokenPair issue(UUID family) {
        String access = Secrets.generate(), refresh = Secrets.generate();
        var now = clock.instant();
        db.sql(
                        "insert into auth_tokens(access_digest,refresh_digest,session_id,access_until,refresh_until) values (?,?,?,?,?)")
                .param(Secrets.digest(access))
                .param(Secrets.digest(refresh))
                .param(family)
                .param(Times.sql(now.plusSeconds(900)))
                .param(Times.sql(now.plus(Duration.ofDays(30))))
                .update();
        return new TokenPair(access, refresh, "Bearer", 900);
    }

    @Transactional
    public Optional<TokenPair> refresh(Refresh input) {
        var key = Secrets.digest(input.refreshToken());
        record Token(UUID family, boolean available, boolean used) {}
        var token =
                db.sql(
                                """
                select s.id, s.revoked_at is null and a.deactivated_at is null and t.refresh_until > ? as available,
                       t.used_at is not null as used from auth_tokens t join auth_sessions s on s.id=t.session_id
                join staff_accounts a on a.id=s.staff_id where t.refresh_digest=? for update of s,t
                """)
                        .param(Times.sql(clock.instant()))
                        .param(key)
                        .query(
                                (rs, n) ->
                                        new Token(
                                                rs.getObject(1, UUID.class),
                                                rs.getBoolean(2),
                                                rs.getBoolean(3)))
                        .optional();
        if (token.isEmpty() || !token.get().available()) return Optional.empty();
        if (token.get().used()) {
            revoke(token.get().family());
            return Optional
                    .empty(); // Commit the family revocation before the controller returns 401.
        }
        db.sql("update auth_tokens set used_at=? where refresh_digest=?")
                .param(Times.sql(clock.instant()))
                .param(key)
                .update();
        return Optional.of(issue(token.get().family()));
    }

    @Transactional
    public void revoke(UUID family) {
        db.sql("update auth_sessions set revoked_at=? where id=? and revoked_at is null")
                .param(Times.sql(clock.instant()))
                .param(family)
                .update();
    }

    @Transactional(readOnly = true)
    public Optional<People> authenticate(String token, boolean device) {
        if (token.length() > 512 || token.isBlank()) return Optional.empty();
        var digest = Secrets.digest(token);
        if (device)
            return db.sql(
                            """
                select m.id from iot_module_credentials c join iot_modules m on m.id=c.iot_module_id
                where c.key_digest=? and c.revoked_at is null and m.retired_at is null
                """)
                    .param(digest)
                    .query((rs, n) -> new People(rs.getLong(1), true, null, Set.of()))
                    .optional();
        record Identity(long id, UUID session) {}
        return db.sql(
                        """
                select a.id,s.id from auth_tokens t join auth_sessions s on s.id=t.session_id
                join staff_accounts a on a.id=s.staff_id where t.access_digest=? and t.access_until>?
                and t.used_at is null and s.revoked_at is null and a.deactivated_at is null
                """)
                .param(digest)
                .param(Times.sql(clock.instant()))
                .query((rs, n) -> new Identity(rs.getLong(1), rs.getObject(2, UUID.class)))
                .optional()
                .map(
                        actor -> {
                            var grants =
                                    db.sql(
                                                    """
                        select distinct p.code from permissions p join role_permissions rp on rp.permission_id=p.id
                        join staff_roles sr on sr.role_id=rp.role_id where sr.staff_account_id=?
                        """)
                                            .param(actor.id())
                                            .query(String.class)
                                            .list();
                            return new People(
                                    actor.id(), false, actor.session(), Set.copyOf(grants));
                        });
    }

    @Transactional
    public void password(long id, PasswordChange body) {
        var actor = People.current();
        if (actor.device() || actor.id() != id) throw ApiException.denied();
        var a = locks.edit(StaffAccount.class, id);
        if (!passwords.matches(body.currentPassword(), a.getPasswordHash()))
            throw ApiException.unauthenticated();
        a.setPasswordHash(passwords.encode(body.newPassword()));
        revokeStaff(id);
    }

    public void revokeStaff(long id) {
        db.sql("update auth_sessions set revoked_at=? where staff_id=? and revoked_at is null")
                .param(Times.sql(clock.instant()))
                .param(id)
                .update();
    }

    public void rateLimit(String remote) {
        int count =
                db.sql(
                                """
            insert into auth_rate_limits(bucket,starts_at,attempts) values (?,clock_timestamp(),1)
            on conflict(bucket) do update set
              attempts=case when auth_rate_limits.starts_at <= clock_timestamp()-interval '1 minute' then 1 else auth_rate_limits.attempts+1 end,
              starts_at=case when auth_rate_limits.starts_at <= clock_timestamp()-interval '1 minute' then clock_timestamp() else auth_rate_limits.starts_at end
            returning attempts
            """)
                        .param(remote)
                        .query(Integer.class)
                        .single();
        if (count > 30)
            throw new ApiException(
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "rate_limited",
                    "Try again after one minute.");
    }
}
