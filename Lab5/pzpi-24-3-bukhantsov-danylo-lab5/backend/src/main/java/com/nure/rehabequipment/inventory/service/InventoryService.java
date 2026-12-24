package com.nure.rehabequipment.inventory.service;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.access.service.Secrets;
import com.nure.rehabequipment.events.service.ReplayService;
import com.nure.rehabequipment.inventory.dto.InventoryDtos.*;
import com.nure.rehabequipment.inventory.entity.*;
import com.nure.rehabequipment.inventory.repository.IotModuleCredentialRepository;
import com.nure.rehabequipment.scheduling.service.SchedulingService;
import com.nure.rehabequipment.shared.*;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
@Transactional
public class InventoryService {
    private final EntityManager em;
    private final Locks locks;
    private final Clock clock;
    private final SchedulingService scheduling;
    private final ReplayService replay;
    private final IotModuleCredentialRepository credentials;

    public InventoryService(
            EntityManager em,
            Locks locks,
            Clock clock,
            SchedulingService scheduling,
            ReplayService replay,
            IotModuleCredentialRepository credentials) {
        this.em = em;
        this.locks = locks;
        this.clock = clock;
        this.scheduling = scheduling;
        this.replay = replay;
        this.credentials = credentials;
    }

    private Instant now() {
        return Times.micro(clock.instant());
    }

    public void badge(BadgeCreate body) {
        People.require("inventory.manage");
        var badge = new NfcBadge();
        badge.setId(uid(body.uid()));
        em.persist(badge);
    }

    public static BadgeUid uid(String hex) {
        if (hex == null || !hex.matches("(?:[0-9a-f]{2})+"))
            throw ApiException.bad("Use a lowercase hexadecimal UID.");
        return new BadgeUid(HexFormat.of().parseHex(hex));
    }

    public void retireBadge(String key, String tag) {
        People.require("inventory.manage");
        locks.topology(true);
        var badge = locks.edit(NfcBadge.class, uid(key));
        Preconditions.match(tag, badge.getVersion());
        if (badge.getRetiredAt() == null) {
            badge.setRetiredAt(now());
            em.flush();
            replay.rebind(null, badge.getId().bytes());
        }
    }

    public long equipment(EquipmentCreate body) {
        People.require("inventory.manage");
        var item = new EquipmentItem();
        item.setInventoryNumber(body.inventoryNumber());
        item.setName(body.name());
        item.setNfcTagUid(uid(body.nfcTagUid()).bytes());
        item.setInspectionIntervalDays(body.inspectionIntervalDays());
        em.persist(item);
        scheduling.commission(item);
        return item.getId();
    }

    public void equipment(long id, String tag, EquipmentEdit body) {
        People.require("inventory.manage");
        locks.topology(false);
        var item = locks.edit(EquipmentItem.class, id);
        Preconditions.match(tag, item.getVersion());
        if (body == null) {
            if (item.getRetiredAt() == null) {
                item.setRetiredAt(now());
                em.flush();
                replay.replay(id, item.getRetiredAt());
            }
            return;
        }
        if (body.name() == null
                && body.inspectionIntervalDays() == null
                && body.nfcTagUid() == null)
            throw ApiException.bad("At least one edited field is required.");
        if (body.name() != null) {
            if (body.name().isBlank()) throw ApiException.bad("Name must contain text.");
            item.setName(body.name());
        }
        if (body.nfcTagUid() != null) item.setNfcTagUid(uid(body.nfcTagUid()).bytes());
        if (body.inspectionIntervalDays() != null)
            item.setInspectionIntervalDays(body.inspectionIntervalDays());
    }

    public long module(ModuleCreate body) {
        People.require("inventory.manage");
        var m = new IotModule();
        m.setDeviceIdentifier(body.deviceIdentifier());
        em.persist(m);
        return m.getId();
    }

    public void retireModule(long id, String tag) {
        People.require("inventory.manage");
        locks.topology(true);
        var m = locks.edit(IotModule.class, id);
        Preconditions.match(tag, m.getVersion());
        if (m.getRetiredAt() == null) m.setRetiredAt(now());
        credentials.findByIotModuleIdAndRevokedAtIsNull(id).ifPresent(c -> c.setRevokedAt(now()));
    }

    public long badgeAssignment(BadgeAssignmentCreate body) {
        People.require("inventory.manage");
        locks.topology(true);
        var a = new BadgeAssignment();
        a.setBadge(locks.require(NfcBadge.class, uid(body.badgeUid())));
        a.setStaffAccount(locks.require(StaffAccount.class, body.staffAccountId()));
        a.setAssignedAt(body.assignedAt());
        em.persist(a);
        em.flush();
        replay.rebind(null, a.getBadge().getId().bytes());
        return a.getId();
    }

    public void endBadge(long id, String tag, EndAssignment body) {
        People.require("inventory.manage");
        locks.topology(true);
        var a = locks.edit(BadgeAssignment.class, id);
        Preconditions.match(tag, a.getVersion());
        end(a.getAssignedAt(), a.getUnassignedAt(), body.unassignedAt());
        a.setUnassignedAt(body.unassignedAt());
        em.flush();
        replay.rebind(null, a.getBadge().getId().bytes());
    }

    public long moduleAssignment(ModuleAssignmentCreate body) {
        People.require("inventory.manage");
        locks.topology(true);
        var a = new IotModuleAssignment();
        a.setIotModule(locks.require(IotModule.class, body.moduleId()));
        a.setEquipmentItem(locks.require(EquipmentItem.class, body.equipmentItemId()));
        a.setAssignedAt(body.assignedAt());
        em.persist(a);
        em.flush();
        replay.rebind(body.moduleId(), null);
        return a.getId();
    }

    public void endModule(long id, String tag, EndAssignment body) {
        People.require("inventory.manage");
        locks.topology(true);
        var a = locks.edit(IotModuleAssignment.class, id);
        Preconditions.match(tag, a.getVersion());
        end(a.getAssignedAt(), a.getUnassignedAt(), body.unassignedAt());
        a.setUnassignedAt(body.unassignedAt());
        em.flush();
        replay.rebind(a.getIotModule().getId(), null);
    }

    private void end(Instant start, Instant existing, Instant end) {
        if (existing != null)
            throw ApiException.conflict("assignment_closed", "This assignment was already closed.");
        if (!end.isAfter(start)) throw ApiException.bad("unassignedAt must follow assignedAt.");
    }

    public IssuedCredential issue(long id, IssueCredential body) {
        People.require("inventory.manage");
        locks.topology(false);
        locks.module(id);
        var module = locks.require(IotModule.class, id);
        if (module.getRetiredAt() != null)
            throw ApiException.conflict("module_retired", "The module has been retired.");
        var active = credentials.findByIotModuleIdAndRevokedAtIsNull(id);
        if (!Objects.equals(
                active.map(IotModuleCredential::getId).orElse(null), body.expectedActiveId()))
            throw ApiException.conflict(
                    "credential_changed", "Read the current credential before rotating.");
        active.ifPresent(c -> c.setRevokedAt(now()));
        em.flush();
        String secret = Secrets.generate();
        var c = new IotModuleCredential();
        c.setIotModule(module);
        c.setKeyDigest(Secrets.digest(secret));
        em.persist(c);
        return new IssuedCredential(
                new CredentialView(c.getId(), id, c.getCreatedAt(), null, c.getVersion()), secret);
    }

    public void revoke(long id, long key, String tag) {
        People.require("inventory.manage");
        locks.topology(false);
        locks.module(id);
        var c = locks.edit(IotModuleCredential.class, key);
        if (c.getIotModule().getId() != id) throw ApiException.missing();
        Preconditions.match(tag, c.getVersion());
        if (c.getRevokedAt() == null) c.setRevokedAt(now());
    }
}
