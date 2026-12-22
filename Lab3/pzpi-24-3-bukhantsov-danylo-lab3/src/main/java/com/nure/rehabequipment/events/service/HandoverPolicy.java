package com.nure.rehabequipment.events.service;

import com.nure.rehabequipment.events.entity.EquipmentEventType;

import java.time.*;
import java.util.*;

public final class HandoverPolicy {
    private HandoverPolicy() {}

    public record Charge(Instant at, int percent) {}

    public record Facts(
            boolean itemActive,
            boolean staffActive,
            boolean reservedForOther,
            boolean commissioned,
            Instant dueAt,
            Integer minimum,
            Duration maximumAge,
            boolean booked,
            boolean faulty) {
        public Facts(boolean itemActive, boolean staffActive, boolean reservedForOther,
                boolean commissioned, Instant dueAt, Integer minimum, Duration maximumAge) {
            this(itemActive, staffActive, reservedForOther, commissioned, dueAt, minimum,
                    maximumAge, false, false);
        }
    }

    public static List<String> readiness(Facts f, Instant at, Long holder, Charge charge) {
        var reasons = new ArrayList<String>();
        if (!f.itemActive()) reasons.add("item_retired");
        if (!f.staffActive()) reasons.add("staff_inactive");
        if (f.faulty()) reasons.add("open_defect");
        if (holder != null) reasons.add("already_checked_out");
        if (f.reservedForOther()) reasons.add("reserved_for_other");
        if (!f.commissioned() || f.dueAt() == null) reasons.add("inspection_required");
        else if (!at.isBefore(f.dueAt())) reasons.add("inspection_overdue");
        if (f.minimum() == null) reasons.add("charge_threshold_missing");
        if (charge == null) reasons.add("telemetry_missing");
        else if (charge.at().isBefore(at.minus(f.maximumAge()))) reasons.add("telemetry_stale");
        else if (f.minimum() != null && charge.percent() < f.minimum())
            reasons.add("charge_below_minimum");
        return List.copyOf(reasons);
    }

    public static String decide(
            EquipmentEventType type,
            Long owner,
            boolean badgeActive,
            Long holder,
            List<String> gates) {
        if (type != EquipmentEventType.checkout && type != EquipmentEventType.return_to_stock)
            return null;
        if (owner == null) return "unmatched_badge";
        if (type == EquipmentEventType.return_to_stock)
            return owner.equals(holder) ? null : "wrong_holder";
        if (!badgeActive) return "badge_retired";
        return gates.isEmpty() ? null : gates.getFirst();
    }
}
