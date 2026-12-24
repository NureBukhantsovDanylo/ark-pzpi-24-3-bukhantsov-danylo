package com.nure.rehabequipment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.nure.rehabequipment.events.dto.EventsDtos.Measurement;
import com.nure.rehabequipment.events.entity.*;
import com.nure.rehabequipment.events.mapper.MeasurementMapper;
import com.nure.rehabequipment.events.service.HandoverPolicy;
import com.nure.rehabequipment.events.service.HandoverPolicy.*;
import com.nure.rehabequipment.inventory.entity.BadgeUid;
import com.nure.rehabequipment.maintenance.entity.RepairStatus;
import com.nure.rehabequipment.maintenance.service.MaintenanceService;
import com.nure.rehabequipment.shared.ApiException;

import org.junit.jupiter.api.Test;

import java.time.*;
import java.util.List;
import java.util.UUID;

class DomainUnitTests {
    private static final Instant NOW =
            Clock.fixed(Instant.parse("2027-01-12T09:00:00Z"), ZoneOffset.UTC).instant();

    @Test
    void evaluatesExactThresholdAndTelemetryAge() {
        var facts =
                new Facts(true, true, false, true, NOW.plusSeconds(1), 45, Duration.ofHours(24));
        assertThat(
                        HandoverPolicy.readiness(
                                facts, NOW, null, new Charge(NOW.minus(Duration.ofHours(24)), 45)))
                .isEmpty();
        assertThat(
                        HandoverPolicy.readiness(
                                facts,
                                NOW,
                                null,
                                new Charge(NOW.minus(Duration.ofHours(24)).minusNanos(1), 45)))
                .containsExactly("telemetry_stale");
        assertThat(HandoverPolicy.readiness(facts, NOW, null, new Charge(NOW, 44)))
                .containsExactly("charge_below_minimum");
    }

    @Test
    void missingFactsAndDueBoundaryPreventCheckout() {
        var facts = new Facts(true, true, true, false, NOW, null, Duration.ofHours(24));
        assertThat(HandoverPolicy.readiness(facts, NOW, null, null))
                .containsExactly(
                        "reserved_for_other",
                        "inspection_required",
                        "charge_threshold_missing",
                        "telemetry_missing");
        facts = new Facts(true, true, false, true, NOW, 0, Duration.ofHours(24));
        assertThat(HandoverPolicy.readiness(facts, NOW, null, new Charge(NOW, 10)))
                .containsExactly("inspection_overdue");
    }

    @Test
    void returnDependsOnCurrentHolder() {
        var gates = List.of("inspection_overdue", "charge_below_minimum");
        assertThat(HandoverPolicy.decide(EquipmentEventType.return_to_stock, 11L, true, 11L, gates))
                .isNull();
        assertThat(HandoverPolicy.decide(EquipmentEventType.return_to_stock, 12L, true, 11L, gates))
                .isEqualTo("wrong_holder");
        assertThat(HandoverPolicy.decide(EquipmentEventType.checkout, null, false, null, gates))
                .isEqualTo("unmatched_badge");
    }

    @Test
    void mapsMeasurementsWithoutLosingNullableValues() {
        var event = new EquipmentEvent();
        var id = UUID.randomUUID();
        event.setId(id);
        var dto = new Measurement(48, true, null, 123, null);
        var row = MeasurementMapper.toEntity(event, dto);
        row.setId(id);
        assertThat(MeasurementMapper.input(row)).isEqualTo(dto);
        assertThat(MeasurementMapper.view(row).eventId()).isEqualTo(id);
        assertThatThrownBy(
                        () ->
                                MeasurementMapper.toEntity(
                                        event, new Measurement(48, false, true, null, null)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void mapsManagedMeasurementUsingGetterContract() {
        var row = mock(EventMeasurement.class);
        when(row.getChargePercent()).thenReturn((short) 100);
        when(row.getOnBase()).thenReturn(true);
        when(row.getChargingDetected()).thenReturn(null);
        when(row.getBatteryVoltageMv()).thenReturn(null);
        when(row.getBufferedEventCount()).thenReturn(null);
        when(row.getChargingCurrentMa()).thenReturn(null);
        assertThat(MeasurementMapper.input(row))
                .isEqualTo(new Measurement(100, true, null, null, null));
    }

    @Test
    void badgeUidUsesContentEqualityAndDefensiveCopies() {
        byte[] bytes = {0, 1, 2};
        var uid = new BadgeUid(bytes);
        bytes[1] = 9;
        uid.bytes()[2] = 9;
        assertThat(uid).hasToString("000102").isEqualTo(new BadgeUid(new byte[] {0, 1, 2}));
    }

    @Test
    void enforcesRepairTransitionsAndSingleChanges() {
        assertThatCode(
                        () ->
                                MaintenanceService.transition(
                                        RepairStatus.draft, RepairStatus.approved, null))
                .doesNotThrowAnyException();
        assertThatCode(
                        () ->
                                MaintenanceService.transition(
                                        RepairStatus.draft, null, "Updated text"))
                .doesNotThrowAnyException();
        assertThatThrownBy(
                        () ->
                                MaintenanceService.transition(
                                        RepairStatus.approved, RepairStatus.closed, null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                MaintenanceService.transition(
                                        RepairStatus.draft, RepairStatus.approved, "Text"))
                .isInstanceOf(ApiException.class);
    }
}
