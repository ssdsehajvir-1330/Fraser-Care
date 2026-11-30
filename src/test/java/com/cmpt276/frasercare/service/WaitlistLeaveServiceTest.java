package com.cmpt276.frasercare.service;

import com.cmpt276.frasercare.model.WaitlistEntry;
import com.cmpt276.frasercare.repository.WaitlistRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WaitlistLeaveServiceTest {

    private WaitlistRepository repository;
    private WaitlistService service;
    private StaffWaitlistService staffWaitlistService;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(WaitlistRepository.class);

        AppointmentBookingService appointments =
            Mockito.mock(AppointmentBookingService.class);

        staffWaitlistService =
            Mockito.mock(StaffWaitlistService.class);

        JdbcTemplate jdbcTemplate =
            Mockito.mock(JdbcTemplate.class);

        service = new WaitlistService(
            repository,
            appointments,
            staffWaitlistService,
            jdbcTemplate
        );

        ReflectionTestUtils.setField(
            service,
            "entityManager",
            Mockito.mock(EntityManager.class)
        );
    }

    private WaitlistEntry entry(Long ownerId, String status) {
        WaitlistEntry result = new WaitlistEntry();
        result.setWaitlistId(7L);
        result.setCustomerId(ownerId);
        result.setStatus(status);
        result.setAppointmentDate(
            LocalDate.now(ZoneId.of("America/Vancouver")).plusDays(1)
        );
        return result;
    }

    @Test
    void ownerCanLeaveWaitingEntry() {
        WaitlistEntry entry = entry(3L, "WAITING");
        when(repository.findById(7L)).thenReturn(Optional.of(entry));

        service.leaveWaitlist(7L, 3L);

        verify(repository).delete(entry);
        verify(repository).flush();
        verify(staffWaitlistService)
            .autoNotifyForDate(entry.getAppointmentDate());
    }

    @Test
    void ownerCanLeaveNotifiedEntry() {
        WaitlistEntry entry = entry(3L, "NOTIFIED");
        when(repository.findById(7L)).thenReturn(Optional.of(entry));

        service.leaveWaitlist(7L, 3L);

        verify(repository).delete(entry);
        verify(repository).flush();
        verify(staffWaitlistService)
            .autoNotifyForDate(entry.getAppointmentDate());
    }

    @Test
    void otherCustomerCannotLeaveEntry() {
        when(repository.findById(7L)).thenReturn(
            Optional.of(entry(3L, "WAITING"))
        );

        assertThrows(IllegalArgumentException.class,
            () -> service.leaveWaitlist(7L, 4L));

        verify(repository, never()).delete(any());
        verifyNoInteractions(staffWaitlistService);
    }

    @Test
    void missingEntryCannotBeDeleted() {
        when(repository.findById(7L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
            () -> service.leaveWaitlist(7L, 3L));

        verify(repository, never()).delete(any());
        verifyNoInteractions(staffWaitlistService);
    }

    @Test
    void completedEntryCannotBeDeleted() {
        when(repository.findById(7L)).thenReturn(
            Optional.of(entry(3L, "BOOKED"))
        );

        assertThrows(IllegalStateException.class,
            () -> service.leaveWaitlist(7L, 3L));

        verify(repository, never()).delete(any());
        verifyNoInteractions(staffWaitlistService);
    }
}
