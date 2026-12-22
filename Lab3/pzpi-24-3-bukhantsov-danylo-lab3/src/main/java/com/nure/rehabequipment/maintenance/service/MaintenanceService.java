package com.nure.rehabequipment.maintenance.service;

import com.nure.rehabequipment.access.entity.StaffAccount;
import com.nure.rehabequipment.events.service.ReplayService;
import com.nure.rehabequipment.inventory.entity.EquipmentItem;
import com.nure.rehabequipment.maintenance.dto.MaintenanceDtos.*;
import com.nure.rehabequipment.maintenance.entity.*;
import com.nure.rehabequipment.maintenance.repository.RepairHistoryRepository;
import com.nure.rehabequipment.maintenance.service.RepairDraftGenerator.DraftContext;
import com.nure.rehabequipment.shared.*;

import jakarta.persistence.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

@Service
public class MaintenanceService {
    private final EntityManager em;
    private final Locks locks;
    private final Receipts receipts;
    private final JdbcClient db;
    private final Clock clock;
    private final ReadService reads;
    private final ReplayService replay;
    private final LocalPhotos photos;
    private final RepairHistoryRepository history;
    private final RepairDraftGenerator draftGenerator;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public record Delivery(boolean created, DefectView view) {}
    public record PhotoContent(String contentType, org.springframework.core.io.Resource resource) {}
    private record UploadReceipt(DefectSubmit defect, List<String> photos) {}

    public MaintenanceService(
            EntityManager em,
            Locks locks,
            Receipts receipts,
            JdbcClient db,
            Clock clock,
            ReadService reads,
            ReplayService replay,
            LocalPhotos photos,
            RepairHistoryRepository history,
            RepairDraftGenerator draftGenerator,
            PlatformTransactionManager transactions) {
        this.em = em;
        this.locks = locks;
        this.receipts = receipts;
        this.db = db;
        this.clock = clock;
        this.reads = reads;
        this.replay = replay;
        this.photos = photos;
        this.history = history;
        this.draftGenerator = draftGenerator;
        this.writeTx = new TransactionTemplate(transactions);
        this.readTx = new TransactionTemplate(transactions);
        this.readTx.setReadOnly(true);
    }

    @Transactional
    public Delivery submit(UUID id, DefectSubmit body) {
        return submit(id, body, body);
    }

    private Delivery submit(UUID id, DefectSubmit body, Object wire) {
        var actor = People.require("maintenance.report");
        locks.topology(false);
        if (!receipts.reserve(
                "defect",
                id,
                actor.source(),
                wire,
                () -> {
                    if (wire != body) return false;
                    var r = locks.require(DefectReport.class, id);
                    return body.equals(
                            new DefectSubmit(
                                    r.getEquipmentItem().getId(),
                                    r.getReportedAt(),
                                    r.getDescription()));
                })) return delivery(id, false);
        locks.item(body.equipmentItemId());
        var report = new DefectReport();
        report.setId(id);
        report.setEquipmentItem(locks.require(EquipmentItem.class, body.equipmentItemId()));
        report.setReportedByStaff(locks.require(StaffAccount.class, actor.id()));
        report.setReportedAt(body.reportedAt());
        report.setDescription(body.description());
        em.persist(report);
        em.flush();
        replay.replay(body.equipmentItemId(), body.reportedAt());
        return delivery(id, true);
    }

    public Delivery submitMultipart(
            UUID id, long author, DefectSubmit body, List<LocalPhotos.Upload> uploads) {
        var actor = People.require("maintenance.report");
        if (author != actor.id()) throw ApiException.denied();
        if (body.reportedAt().isAfter(clock.instant()))
            throw ApiException.bad("A defect's timestamp cannot be in the future.");
        var wire =
                new UploadReceipt(body, uploads.stream().map(LocalPhotos.Upload::digest).toList());

        record Stored(Delivery delivery, DraftContext context) {}
        Stored stored =
                writeTx.execute(
                        tx -> {
                            var delivery = submit(id, body, wire);
                            if (!delivery.created()) return new Stored(delivery, null);
                            var report = locks.require(DefectReport.class, id);
                            for (var upload : uploads) {
                                var photo = new DefectPhoto();
                                photo.setDefectReport(report);
                                photo.setObjectKey(photos.store(upload));
                                photo.setContentType(upload.contentType());
                                em.persist(photo);
                            }
                            em.flush();
                            return new Stored(delivery(id, true), draftContext(report));
                        });
        if (!stored.delivery().created()) return stored.delivery();

        String generatedDraft = draftGenerator.generate(stored.context());
        return writeTx.execute(
                tx -> {
                    locks.topology(false);
                    var report = locks.edit(DefectReport.class, id);
                    var latest = latestRepair(id);
                    if (latest.isEmpty() || status(latest.get()) == RepairStatus.rejected) {
                        newRepair(report, generatedDraft);
                        em.flush();
                    }
                    return delivery(id, true);
                });
    }

    @Transactional(readOnly = true)
    public PhotoContent download(UUID report, long id) {
        var actor = People.require("maintenance.report");
        var photo = locks.require(DefectPhoto.class, id);
        if (!photo.getDefectReport().getId().equals(report) || photo.getContentType() == null)
            throw ApiException.missing();
        actor.own(photo.getDefectReport().getReportedByStaff().getId());
        return new PhotoContent(photo.getContentType(), photos.open(photo.getObjectKey()));
    }

    private Delivery delivery(UUID id, boolean created) {
        return new Delivery(created, reads.result(Resource.Defect, null, id, DefectView.class));
    }

    @Transactional
    public void edit(UUID id, String tag, DefectEdit body) {
        var actor = People.require("maintenance.report");
        locks.topology(false);
        var report = locks.edit(DefectReport.class, id);
        actor.own(report.getReportedByStaff().getId());
        Preconditions.match(tag, report.getVersion());
        report.setDescription(body.description());
    }

    @Transactional
    public long photo(UUID id, PhotoRegister body) {
        var actor = People.require("maintenance.report");
        locks.topology(false);
        var report = locks.edit(DefectReport.class, id);
        actor.own(report.getReportedByStaff().getId());
        var photo = new DefectPhoto();
        photo.setDefectReport(report);
        photo.setObjectKey(body.objectKey());
        em.persist(photo);
        touchReport(id, clock.instant());
        return photo.getId();
    }

    private void touchReport(UUID id, Instant at) {
        db.sql("update defect_reports set updated_at=?,version=version+1 where id=?")
                .param(Times.sql(at))
                .param(id)
                .update();
    }

    @Transactional
    public long repair(RepairCreate body) {
        People.require("maintenance.manage");
        locks.topology(false);
        var report = locks.edit(DefectReport.class, body.defectReportId());
        var latest = latestRepair(body.defectReportId());
        if (latest.isPresent() && status(latest.get()) != RepairStatus.rejected)
            throw ApiException.conflict(
                    "repair_attempt_exists", "A new attempt is allowed after a rejection.");
        return newRepair(report, body.generatedText());
    }

    public long generateDraft(UUID reportId) {
        People.require("maintenance.manage");
        record Prepared(Long existingRepairId, DraftContext context) {}
        Prepared prepared =
                readTx.execute(
                        tx -> {
                            var report = locks.require(DefectReport.class, reportId);
                            var latest = latestRepair(reportId);
                            if (latest.isPresent() && status(latest.get()) != RepairStatus.rejected) {
                                return new Prepared(latest.get(), null);
                            }
                            return new Prepared(null, draftContext(report));
                        });
        if (prepared.existingRepairId() != null) return prepared.existingRepairId();

        String generatedDraft = draftGenerator.generate(prepared.context());
        return writeTx.execute(
                tx -> {
                    locks.topology(false);
                    var report = locks.edit(DefectReport.class, reportId);
                    var latest = latestRepair(reportId);
                    if (latest.isPresent() && status(latest.get()) != RepairStatus.rejected) {
                        return latest.get();
                    }
                    return newRepair(report, generatedDraft);
                });
    }

    private Optional<Long> latestRepair(UUID reportId) {
        return db.sql("select id from repair_requests where defect_report_id=? order by created_at desc,id desc limit 1")
                .param(reportId).query(Long.class).optional();
    }

    private long newRepair(DefectReport report, String text) {
        var repair = new RepairRequest();
        repair.setDefectReport(report);
        repair.setGeneratedText(text);
        em.persist(repair);
        return repair.getId();
    }

    private DraftContext draftContext(DefectReport report) {
        var equipment = report.getEquipmentItem();
        long item = equipment.getId();
        return new DraftContext(
                equipment.getName(),
                equipment.getInventoryNumber(),
                report.getReportedAt(),
                report.getDescription(),
                history.latestTelemetry(item),
                history.latestHandovers(item),
                history.previousDefects(item, report.getId()),
                history.previousRepairs(item, report.getId()),
                history.staffIdentifiers());
    }

    @Transactional(readOnly = true)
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

    @Transactional
    public int change(long id, RepairChangeCreate body, String tag) {
        var actor = People.require("maintenance.manage");
        locks.topology(false);
        var initial = locks.require(RepairRequest.class, id);
        long item = initial.getDefectReport().getEquipmentItem().getId();
        locks.item(item);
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
        if (body.newStatus() == RepairStatus.closed) {
            em.flush();
            touchReport(repair.getDefectReport().getId(), change.getChangedAt());
            replay.replay(item, change.getChangedAt());
        }
        return revision;
    }
}
