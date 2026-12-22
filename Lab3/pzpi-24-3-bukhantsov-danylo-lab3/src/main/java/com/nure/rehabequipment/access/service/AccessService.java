package com.nure.rehabequipment.access.service;

import com.nure.rehabequipment.access.dto.AccessDtos.*;
import com.nure.rehabequipment.access.entity.*;
import com.nure.rehabequipment.admin.service.AuditLogService;
import com.nure.rehabequipment.events.service.ReplayService;
import com.nure.rehabequipment.shared.*;

import jakarta.persistence.EntityManager;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;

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
    private final AuditLogService audit;

    public AccessService(
            EntityManager em,
            JdbcClient db,
            Locks locks,
            PasswordEncoder encoder,
            Clock clock,
            SessionService sessions,
            ReplayService replay,
            AuditLogService audit) {
        this.em = em;
        this.db = db;
        this.locks = locks;
        this.encoder = encoder;
        this.clock = clock;
        this.sessions = sessions;
        this.replay = replay;
        this.audit = audit;
    }

    public long createStaff(StaffCreate body) {
        People.require("access.manage");
        var user = new StaffAccount();
        user.setUsername(SessionService.username(body.username()));
        user.setDisplayName(body.displayName());
        user.setPasswordHash(encoder.encode(body.password()));
        em.persist(user);
        audit.recordCurrent(
                "staff.created",
                "/api/v1/staff-accounts/" + user.getId(),
                Map.of("staffId", user.getId(), "username", user.getUsername()));
        return user.getId();
    }

    public void editStaff(long id, String tag, StaffEdit body) {
        People.require("access.manage");
        var user = locks.edit(StaffAccount.class, id);
        Preconditions.match(tag, user.getVersion());
        String previousName = user.getDisplayName();
        user.setDisplayName(body.displayName());
        audit.recordCurrent(
                "staff.edited",
                "/api/v1/staff-accounts/" + id,
                Map.of("staffId", id, "previousDisplayName", previousName, "displayName", body.displayName()));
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
            audit.recordCurrent(
                    "staff.deactivated",
                    "/api/v1/staff-accounts/" + id,
                    Map.of("staffId", id, "username", user.getUsername()));
        }
        sessions.revokeStaff(id);
    }

    public long createRole(RoleCreate body) {
        People.require("access.manage");
        var role = new Role();
        role.setCode(body.code());
        role.setNameUk(body.nameUk());
        em.persist(role);
        audit.recordCurrent(
                "role.created",
                "/api/v1/roles/" + role.getId(),
                Map.of("roleId", role.getId(), "code", role.getCode()));
        return role.getId();
    }

    public long createPermission(PermissionCreate body) {
        People.require("access.manage");
        var permission = new Permission();
        permission.setCode(body.code());
        permission.setNameUk(body.nameUk());
        em.persist(permission);
        audit.recordCurrent(
                "permission.created",
                "/api/v1/permissions/" + permission.getId(),
                Map.of("permissionId", permission.getId(), "code", permission.getCode()));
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
            audit.recordCurrent(
                    "role.renamed",
                    "/api/v1/roles/" + id,
                    Map.of("roleId", id, "code", role.getCode(), "nameUk", body.nameUk()));
        } else {
            if (db.sql(
                            "select exists(select 1 from staff_roles where role_id=? union all select 1 from role_permissions where role_id=?)")
                    .param(id)
                    .param(id)
                    .query(Boolean.class)
                    .single()) throw used();
            String code = role.getCode();
            em.remove(role);
            audit.recordCurrent(
                    "role.deleted",
                    "/api/v1/roles/" + id,
                    Map.of("roleId", id, "code", code));
        }
    }

    public void permission(long id, String tag, NameWrite body) {
        People.require("access.manage");
        var p = locks.edit(Permission.class, id);
        Preconditions.match(tag, p.getVersion());
        if (body != null) {
            p.setNameUk(body.nameUk());
            audit.recordCurrent(
                    "permission.renamed",
                    "/api/v1/permissions/" + id,
                    Map.of("permissionId", id, "code", p.getCode(), "nameUk", body.nameUk()));
        } else {
            if (db.sql("select exists(select 1 from role_permissions where permission_id=?)")
                    .param(id)
                    .query(Boolean.class)
                    .single()) throw used();
            String code = p.getCode();
            em.remove(p);
            audit.recordCurrent(
                    "permission.deleted",
                    "/api/v1/permissions/" + id,
                    Map.of("permissionId", id, "code", code));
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
        if (grant) {
            boolean created =
                    db.sql(
                                            "insert into staff_roles(staff_account_id,role_id) values (?,?) on conflict do nothing")
                                    .param(staffId)
                                    .param(roleId)
                                    .update()
                            == 1;
            if (created)
                audit.recordCurrent(
                        "staff_role.granted",
                        "/api/v1/staff-accounts/" + staffId + "/roles/" + roleId,
                        Map.of("staffId", staffId, "roleId", roleId));
            return created;
        }
        int removed =
                db.sql("delete from staff_roles where staff_account_id=? and role_id=?")
                        .param(staffId)
                        .param(roleId)
                        .update();
        if (removed > 0)
            audit.recordCurrent(
                    "staff_role.revoked",
                    "/api/v1/staff-accounts/" + staffId + "/roles/" + roleId,
                    Map.of("staffId", staffId, "roleId", roleId));
        return false;
    }

    public boolean rolePermission(long roleId, long permId, boolean grant) {
        People.require("access.manage");
        locks.edit(Role.class, roleId);
        locks.edit(Permission.class, permId);
        if (grant) {
            boolean created =
                    db.sql(
                                            "insert into role_permissions(role_id,permission_id) values (?,?) on conflict do nothing")
                                    .param(roleId)
                                    .param(permId)
                                    .update()
                            == 1;
            if (created)
                audit.recordCurrent(
                        "role_permission.granted",
                        "/api/v1/roles/" + roleId + "/permissions/" + permId,
                        Map.of("roleId", roleId, "permissionId", permId));
            return created;
        }
        int removed =
                db.sql("delete from role_permissions where role_id=? and permission_id=?")
                        .param(roleId)
                        .param(permId)
                        .update();
        if (removed > 0)
            audit.recordCurrent(
                    "role_permission.revoked",
                    "/api/v1/roles/" + roleId + "/permissions/" + permId,
                    Map.of("roleId", roleId, "permissionId", permId));
        return false;
    }
}
