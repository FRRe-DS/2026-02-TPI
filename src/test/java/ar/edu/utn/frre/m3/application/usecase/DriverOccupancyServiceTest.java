package ar.edu.utn.frre.m3.application.usecase;

import ar.edu.utn.frre.m3.application.port.*;
import ar.edu.utn.frre.m3.domain.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Contrato M3 2.0.0 + M5 1.5.3: cuando M5 confirma la aceptación, M3 pasa a Ana a OCUPADO y se lo avisa a M4
 * (M5 no le avisa la aceptación a M4: "el paso de libre a ocupado lo gestionan M3 y M4 entre ellos").
 */
class DriverOccupancyServiceTest {

    static final Instant NOW = Instant.parse("2026-11-29T15:00:00Z");
    UUID anaId = UUID.randomUUID(), carId = UUID.randomUUID();
    DriverRepository drivers; AvailabilityIntentRepository intents; OutboxRepository outbox; AuditLogRepository audit;
    DriverOccupancyService occupancy; Driver ana; AvailabilityIntent intent;

    @BeforeEach
    void setUp() {
        drivers = mock(DriverRepository.class); intents = mock(AvailabilityIntentRepository.class);
        outbox = mock(OutboxRepository.class); audit = mock(AuditLogRepository.class);
        UnitOfWork inline = new UnitOfWork() {
            public <T> T executeInTransaction(Supplier<T> action) { return action.get(); }
            public void executeInTransaction(Runnable action) { action.run(); }
        };
        occupancy = new DriverOccupancyService(drivers, intents, outbox, audit, inline, Clock.fixed(NOW, ZoneOffset.UTC));
        ana = new Driver(anaId, "ana", "Ana", QualificationStatus.APPROVED, 4, NOW, NOW);
        when(drivers.findByIdWithPessimisticLock(anaId)).thenReturn(Optional.of(ana));
        intent = new AvailabilityIntent(UUID.randomUUID(), anaId, carId, true, true, IntentStatus.APPLIED, 2, 2L, NOW, NOW, NOW);
        when(intents.findByDriverId(anaId)).thenReturn(Optional.of(intent));
        when(intents.save(any())).thenAnswer(c -> c.getArgument(0));
    }

    @Test @DisplayName("Aceptó un viaje: intención ocupada, versiones +1 y M4 recibe available=false")
    void occupyMarksIntentBumpsVersionsAndEnqueuesUnavailableForM4() {
        occupancy.occupy(anaId, "corr-1");
        var saved = ArgumentCaptor.forClass(AvailabilityIntent.class);
        verify(intents).save(saved.capture());
        assertTrue(saved.getValue().isOccupied());
        assertEquals(3, saved.getValue().getDesiredVersion());
        assertEquals(5, ana.getVersion());
        verify(drivers).save(ana);
        verify(outbox).enqueue(argThat(i -> i.isOccupied() && !i.effectiveAvailable()), eq("corr-1"));
        verify(audit).append(eq("AvailabilityIntent"), eq(intent.getId()), eq("OCCUPY"), anyString(), eq("corr-1"), anyString());
    }

    @Test @DisplayName("Ocupar dos veces no vuelve a encolar ni a subir versiones")
    void occupyingTwiceDoesNotEnqueueTwice() {
        occupancy.occupy(anaId, "corr-1");
        occupancy.occupy(anaId, "corr-2");
        verify(outbox, times(1)).enqueue(any(), any());
        assertEquals(5, ana.getVersion());
    }

    @Test @DisplayName("Sin intención (nunca se conectó): no puede quedar ocupada")
    void occupyWithoutIntentIsRejected() {
        when(intents.findByDriverId(anaId)).thenReturn(Optional.empty());
        assertThrows(ar.edu.utn.frre.m3.application.exception.TransicionInvalidaException.class, () -> occupancy.occupy(anaId, "c"));
        verifyNoInteractions(outbox);
    }
}
