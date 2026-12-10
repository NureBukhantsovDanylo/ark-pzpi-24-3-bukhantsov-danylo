package com.nure.rehabequipment.maintenance.service;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.maintenance.entity.*;
import com.nure.rehabequipment.shared.*;

import jakarta.persistence.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.*;

@Service
@Transactional
public class MaintenanceService {
    private final EntityManager em;
    private final Locks locks;
    private final Receipts receipts;
    private final JdbcClient db;
    private final Clock clock;
    private final ReadService reads;

    public record Delivery(boolean created, DefectView view) {}

    public MaintenanceService(
            EntityManager em,
            Locks locks,
            Receipts receipts,
            JdbcClient db,
            Clock clock,
            ReadService reads) {
        this.em = em;
        this.locks = locks;
        this.receipts = receipts;
        this.db = db;
        this.clock = clock;
        this.reads = reads;
    }

    public Delivery submit(UUID id, DefectSubmit body) {
        var actor = People.require("maintenance.report");
        locks.topology(false);
        if (!receipts.reserve(
                "defect",
                id,
                actor.source(),
                body,
                () -> {
                    var r = locks.require(DefectReport.class, id);
                    return body.equals(
                            new DefectSubmit(
                                    r.getEquipmentItem().getId(),
                                    r.getReportedAt(),
                                    r.getDescription()));
                })) return delivery(id, false);
        var report = new DefectReport();
        report.setId(id);
        report.setEquipmentItem(locks.require(EquipmentItem.class, body.equipmentItemId()));
        report.setReportedByStaff(locks.require(StaffAccount.class, actor.id()));
        report.setReportedAt(body.reportedAt());
        report.setDescription(body.description());
        em.persist(report);
        em.flush();
        return delivery(id, true);
    }

    private Delivery delivery(UUID id, boolean created) {
        return new Delivery(created, reads.result(Resource.Defect, null, id, DefectView.class));
    }

    public void edit(UUID id, String tag, DefectEdit body) {
        var actor = People.require("maintenance.report");
        locks.topology(false);
        var report = locks.edit(DefectReport.class, id);
        actor.own(report.getReportedByStaff().getId());
        Preconditions.match(tag, report.getVersion());
        report.setDescription(body.description());
    }

    public long photo(UUID id, PhotoRegister body) {
        var actor = People.require("maintenance.report");
        locks.topology(false);
        var report = locks.edit(DefectReport.class, id);
        actor.own(report.getReportedByStaff().getId());
        var photo = new DefectPhoto();
        photo.setDefectReport(report);
        photo.setObjectKey(body.objectKey());
        em.persist(photo);
        db.sql("update defect_reports set updated_at=?,version=version+1 where id=?")
                .param(Times.sql(clock.instant()))
                .param(id)
                .update();
        return photo.getId();
    }

    public long repair(RepairCreate body) {
        People.require("maintenance.manage");
        locks.topology(false);
        var report = locks.edit(DefectReport.class, body.defectReportId());
        var latest =
                db.sql(
                                "select id from repair_requests where defect_report_id=? order by created_at desc,id desc limit 1")
                        .param(body.defectReportId())
                        .query(Long.class)
                        .optional();
        if (latest.isPresent() && status(latest.get()) != RepairStatus.rejected)
            throw ApiException.conflict(
                    "repair_attempt_exists", "A new attempt is allowed after a rejection.");
        var repair = new RepairRequest();
        repair.setDefectReport(report);
        repair.setGeneratedText(body.generatedText());
        em.persist(repair);
        return repair.getId();
    }

    public RepairStatus status(long id) {
        return db.sql(
                        "select new_status::text from repair_changes where repair_request_id=? and new_status is not null order by revision_no desc limit 1")
                .param(id)
                .query(String.class)
                .optional()
                .map(RepairStatus::valueOf)
                .orElse(RepairStatus.draft);
    }

    public static void transition(RepairStatus from, RepairStatus to, String text) {
        if ((to == null) == (text == null))
            throw ApiException.bad("Supply exactly one status or draft text.");
        if (text != null && text.isBlank()) throw ApiException.bad("Draft text must contain text.");
        boolean allowed =
                text != null
                        ? from == RepairStatus.draft
                        : switch (from) {
                            case draft ->
                                    to == RepairStatus.approved || to == RepairStatus.rejected;
                            case approved -> to == RepairStatus.in_repair;
                            case in_repair -> to == RepairStatus.closed;
                            default -> false;
                        };
        if (!allowed)
            throw ApiException.conflict(
                    "repair_transition_invalid",
                    "The requested change is invalid for the current repair status.");
    }

    public int change(long id, RepairChangeCreate body, String tag) {
        var actor = People.require("maintenance.manage");
        locks.topology(false);
        var repair = locks.edit(RepairRequest.class, id);
        Preconditions.match(tag, repair.getVersion());
        if (body.newStatus() == RepairStatus.approved || body.newStatus() == RepairStatus.rejected)
            People.require("repair.approve");
        transition(status(id), body.newStatus(), body.newDraftText());
        int revision =
                db.sql(
                                "update repair_requests set revision_sequence=revision_sequence+1,updated_at=?,version=version+1 where id=? returning revision_sequence")
                        .param(Times.sql(clock.instant()))
                        .param(id)
                        .query(Integer.class)
                        .single();
        var change = new RepairChange();
        change.setId(new RepairChangeId(id, revision));
        change.setRepairRequest(repair);
        change.setChangedByStaff(locks.require(StaffAccount.class, actor.id()));
        change.setNewStatus(body.newStatus());
        change.setNewDraftText(body.newDraftText());
        em.persist(change);
        return revision;
    }
}
