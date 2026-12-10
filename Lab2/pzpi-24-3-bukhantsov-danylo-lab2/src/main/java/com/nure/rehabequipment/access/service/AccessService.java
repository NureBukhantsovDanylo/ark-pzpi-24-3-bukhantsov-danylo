package com.nure.rehabequipment.access.service;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.access.entity.*;
import com.nure.rehabequipment.events.service.ReplayService;
import com.nure.rehabequipment.shared.*;

import jakarta.persistence.EntityManager;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@Transactional
public class AccessService {
    private final EntityManager em;
    private final JdbcClient db;
    private final Locks locks;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final SessionService sessions;
    private final ReplayService replay;

    public AccessService(
            EntityManager em,
            JdbcClient db,
            Locks locks,
            PasswordEncoder encoder,
            Clock clock,
            SessionService sessions,
            ReplayService replay) {
        this.em = em;
        this.db = db;
        this.locks = locks;
        this.encoder = encoder;
        this.clock = clock;
        this.sessions = sessions;
        this.replay = replay;
    }

    public long createStaff(StaffCreate body) {
        People.require("access.manage");
        var user = new StaffAccount();
        user.setUsername(SessionService.username(body.username()));
        user.setDisplayName(body.displayName());
        user.setPasswordHash(encoder.encode(body.password()));
        em.persist(user);
        return user.getId();
    }

    public void editStaff(long id, String tag, StaffEdit body) {
        People.require("access.manage");
        var user = locks.edit(StaffAccount.class, id);
        Preconditions.match(tag, user.getVersion());
        user.setDisplayName(body.displayName());
    }

    public void deactivate(long id, String tag) {
        People.require("access.manage");
        locks.topology(true);
        var user = locks.edit(StaffAccount.class, id);
        Preconditions.match(tag, user.getVersion());
        if (user.getDeactivatedAt() == null) {
            user.setDeactivatedAt(Times.micro(clock.instant()));
            em.flush();
            replay.replayForStaff(id, user.getDeactivatedAt());
        }
        sessions.revokeStaff(id);
    }

    public long createRole(RoleCreate body) {
        People.require("access.manage");
        var role = new Role();
        role.setCode(body.code());
        role.setNameUk(body.nameUk());
        em.persist(role);
        return role.getId();
    }

    public long createPermission(PermissionCreate body) {
        People.require("access.manage");
        var permission = new Permission();
        permission.setCode(body.code());
        permission.setNameUk(body.nameUk());
        em.persist(permission);
        return permission.getId();
    }

    public void role(long id, String tag, NameWrite body) {
        People.require("access.manage");
        var role = locks.edit(Role.class, id);
        Preconditions.match(tag, role.getVersion());
        if (body != null) {
            if (body.nameUk().length() > 100)
                throw ApiException.bad("Role names allow at most 100 characters.");
            role.setNameUk(body.nameUk());
        } else {
            if (db.sql(
                            "select exists(select 1 from staff_roles where role_id=? union all select 1 from role_permissions where role_id=?)")
                    .param(id)
                    .param(id)
                    .query(Boolean.class)
                    .single()) throw used();
            em.remove(role);
        }
    }

    public void permission(long id, String tag, NameWrite body) {
        People.require("access.manage");
        var p = locks.edit(Permission.class, id);
        Preconditions.match(tag, p.getVersion());
        if (body != null) p.setNameUk(body.nameUk());
        else {
            if (db.sql("select exists(select 1 from role_permissions where permission_id=?)")
                    .param(id)
                    .query(Boolean.class)
                    .single()) throw used();
            em.remove(p);
        }
    }

    private ApiException used() {
        return ApiException.conflict(
                "grant_in_use", "Remove existing grants before deleting this resource.");
    }

    public boolean staffRole(long staffId, long roleId, boolean grant) {
        People.require("access.manage");
        locks.edit(StaffAccount.class, staffId);
        locks.edit(Role.class, roleId);
        if (grant)
            return db.sql(
                                    "insert into staff_roles(staff_account_id,role_id) values (?,?) on conflict do nothing")
                            .param(staffId)
                            .param(roleId)
                            .update()
                    == 1;
        db.sql("delete from staff_roles where staff_account_id=? and role_id=?")
                .param(staffId)
                .param(roleId)
                .update();
        return false;
    }

    public boolean rolePermission(long roleId, long permId, boolean grant) {
        People.require("access.manage");
        locks.edit(Role.class, roleId);
        locks.edit(Permission.class, permId);
        if (grant)
            return db.sql(
                                    "insert into role_permissions(role_id,permission_id) values (?,?) on conflict do nothing")
                            .param(roleId)
                            .param(permId)
                            .update()
                    == 1;
        db.sql("delete from role_permissions where role_id=? and permission_id=?")
                .param(roleId)
                .param(permId)
                .update();
        return false;
    }
}
