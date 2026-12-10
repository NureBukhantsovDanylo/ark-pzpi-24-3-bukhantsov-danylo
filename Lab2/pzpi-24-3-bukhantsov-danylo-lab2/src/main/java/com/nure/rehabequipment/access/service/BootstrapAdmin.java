package com.nure.rehabequipment.access.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BootstrapAdmin implements ApplicationRunner {
    private final JdbcClient db;
    private final PasswordEncoder encoder;
    private final String username, password;

    public BootstrapAdmin(
            JdbcClient db,
            PasswordEncoder encoder,
            @Value("${rehab.bootstrap.username}") String username,
            @Value("${rehab.bootstrap.password}") String password) {
        this.db = db;
        this.encoder = encoder;
        this.username = username;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (username.isBlank() && password.isBlank()) return;
        if (username.isBlank() || username.length() > 120 )
            throw new IllegalStateException(
                    "Provide a bootstrap username and password of at least 12 characters.");
        db.sql("select pg_advisory_xact_lock(7824351202)").query((rs, n) -> true).single();
        if (db.sql(
                        """
                select exists (select 1 from staff_accounts a join staff_roles s on s.staff_account_id=a.id
                    join roles r on s.role_id=r.id where a.deactivated_at is null and r.code='facility_admin')
                """)
                .query(Boolean.class)
                .single()) return;
        long id =
                db.sql(
                                "insert into staff_accounts(username,display_name,password_hash) values (?,'Facility administrator',?) returning id")
                        .param(SessionService.username(username))
                        .param(encoder.encode(password))
                        .query(Long.class)
                        .single();
        db.sql(
                        "insert into staff_roles(staff_account_id,role_id) select ?,id from roles where code='facility_admin'")
                .param(id)
                .update();
    }
}
