package com.cmpt276.frasercare.service;

import com.cmpt276.frasercare.model.Appointment;
import com.cmpt276.frasercare.model.WaitlistEntry;
import com.cmpt276.frasercare.repository.WaitlistRepository;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class WaitlistServiceTest {

    private WaitlistRepository waitlistRepository;
    private WaitlistService waitlistService;
    private AppointmentBookingService appointmentBookingService;
    private StaffWaitlistService staffWaitlistService;

    @BeforeEach
    void setUp() {
        waitlistRepository = Mockito.mock(WaitlistRepository.class);

        appointmentBookingService =
            Mockito.mock(AppointmentBookingService.class);
        staffWaitlistService = Mockito.mock(StaffWaitlistService.class);

        waitlistService = new WaitlistService(
            waitlistRepository,
            appointmentBookingService,
            staffWaitlistService,
            Mockito.mock(JdbcTemplate.class)
        );

        ReflectionTestUtils.setField(
            waitlistService,
            "entityManager",
            Mockito.mock(EntityManager.class)
        );
    }

    // Test 1: Reject missing required information
    @Test
    void joinWaitlist_missingCustomerId_throwsException() {
        WaitlistEntry entry = createValidEntry();
        entry.setCustomerId(null);

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.joinWaitlist(entry));
    }

    // Test 2: Reject appointment dates in the past
    @Test
    void joinWaitlist_pastDate_throwsException() {
        WaitlistEntry entry = createValidEntry();
        entry.setAppointmentDate(
            LocalDate.now(ZoneId.of("America/Vancouver")).minusDays(1)
        );

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.joinWaitlist(entry));
    }

    // Test 3: Reject an end time before the start time
    @Test
    void joinWaitlist_invalidTimeRange_throwsException() {
        WaitlistEntry entry = createValidEntry();
        entry.setEndTime(LocalTime.of(13, 0));

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.joinWaitlist(entry));
    }

    // Test 4: Reject an available appointment slot
    @Test
    void joinWaitlist_availableSlot_throwsException() {
        WaitlistEntry entry = createValidEntry();

        Mockito.when(appointmentBookingService.isWaitlistEligibleSlot(
            entry.getServiceId(),
            entry.getAppointmentDate(),
            entry.getStartTime(),
            entry.getEndTime()
        )).thenReturn(false);

        assertThrows(IllegalStateException.class,
            () -> waitlistService.joinWaitlist(entry));
    }

    // Test 5: Allow joining the waitlist for a booked slot
    @Test
    void joinWaitlist_fullyBookedSlot_savesEntry() {
        WaitlistEntry entry = createValidEntry();

        stubEligibleSlot(entry);

        Mockito.when(waitlistRepository.save(entry))
            .thenReturn(entry);

        WaitlistEntry result = waitlistService.joinWaitlist(entry);

        assertNotNull(result);
        assertEquals("WAITING", result.getStatus());

        Mockito.verify(waitlistRepository).save(entry);
    }

    // Test 6: Reject duplicate waitlist registration
    @Test
    void joinWaitlist_duplicateRegistration_throwsException() {
        WaitlistEntry entry = createValidEntry();

        WaitlistEntry existingEntry = createValidEntry();
        existingEntry.setStatus("WAITING");

        stubEligibleSlot(entry);

        Mockito.when(
            waitlistRepository
                .findByServiceIdAndAppointmentDateAndStartTimeOrderByJoinedAtAscWaitlistIdAsc(
                    entry.getServiceId(),
                    entry.getAppointmentDate(),
                    entry.getStartTime()
                )
        ).thenReturn(List.of(existingEntry));

        IllegalStateException exception = assertThrows(
            IllegalStateException.class,
            () -> waitlistService.joinWaitlist(entry)
        );

        assertEquals(
            "Customer is already on this waitlist.",
            exception.getMessage()
        );

        Mockito.verify(waitlistRepository, Mockito.never())
            .save(Mockito.any(WaitlistEntry.class));
    }

    // WAIT-7: Waiting count tests

    // Test 7: Return the number of waiting customers
    @Test
    void getWaitingCount_threeWaitingCustomers_returnsThree() {
        Long serviceId = 1L;
        LocalDate date = LocalDate.of(2026, 12, 1);
        LocalTime startTime = LocalTime.of(14, 0);

        Mockito.when(
            waitlistRepository
                .countByServiceIdAndAppointmentDateAndStartTimeAndStatus(
                    serviceId, date, startTime, "WAITING"
                )
        ).thenReturn(3L);

        long count = waitlistService.getWaitingCount(
            serviceId, date, startTime
        );

        assertEquals(3L, count);

        Mockito.verify(waitlistRepository)
            .countByServiceIdAndAppointmentDateAndStartTimeAndStatus(
                serviceId, date, startTime, "WAITING"
            );
    }

    // Test 8: Return zero when nobody is waiting
    @Test
    void getWaitingCount_emptyWaitlist_returnsZero() {
        Long serviceId = 1L;
        LocalDate date = LocalDate.of(2026, 12, 1);
        LocalTime startTime = LocalTime.of(14, 0);

        Mockito.when(
            waitlistRepository
                .countByServiceIdAndAppointmentDateAndStartTimeAndStatus(
                    serviceId, date, startTime, "WAITING"
                )
        ).thenReturn(0L);

        long count = waitlistService.getWaitingCount(
            serviceId, date, startTime
        );

        assertEquals(0L, count);
    }

    // Test 9: Reject incomplete appointment information
    @Test
    void getWaitingCount_missingInformation_throwsException() {
        LocalDate date = LocalDate.of(2026, 12, 1);
        LocalTime startTime = LocalTime.of(14, 0);

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.getWaitingCount(
                null, date, startTime
            ));

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.getWaitingCount(
                1L, null, startTime
            ));

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.getWaitingCount(
                1L, date, null
            ));

        Mockito.verifyNoInteractions(waitlistRepository);
    }

    // Test 10: Reject exact appointment overlap
    @Test
    void joinWaitlist_sameAppointmentTime_throwsException() {
        WaitlistEntry entry = createValidEntry();

        Appointment appointment = createAppointment(
            entry,
            entry.getAppointmentDate(),
            LocalTime.of(14, 0),
            LocalTime.of(14, 15),
            "BOOKED"
        );

        stubEligibleSlot(entry);

        Mockito.when(
            appointmentBookingService.getAppointmentsByCustomerId(
                entry.getCustomerId()
            )
        ).thenReturn(List.of(appointment));

        IllegalStateException exception = assertThrows(
            IllegalStateException.class,
            () -> waitlistService.joinWaitlist(entry)
        );

        assertEquals(
            "You already have a booked appointment that overlaps this waitlist slot.",
            exception.getMessage()
        );

        Mockito.verify(waitlistRepository, Mockito.never())
            .save(Mockito.any(WaitlistEntry.class));
    }

    // Test 11: Reject partially overlapping appointment
    @Test
    void joinWaitlist_partialOverlap_throwsException() {
        WaitlistEntry entry = createValidEntry();

        Appointment appointment = createAppointment(
            entry,
            entry.getAppointmentDate(),
            LocalTime.of(13, 45),
            LocalTime.of(14, 5),
            "BOOKED"
        );

        stubEligibleSlot(entry);

        Mockito.when(
            appointmentBookingService.getAppointmentsByCustomerId(
                entry.getCustomerId()
            )
        ).thenReturn(List.of(appointment));

        assertThrows(IllegalStateException.class,
            () -> waitlistService.joinWaitlist(entry));

        Mockito.verify(waitlistRepository, Mockito.never())
            .save(Mockito.any(WaitlistEntry.class));
    }

    // Test 12: Allow appointments that do not overlap
    @Test
    void joinWaitlist_backToBackAppointments_savesEntry() {
        WaitlistEntry entry = createValidEntry();

        // Existing appointment ends exactly when the waitlist slot begins
        Appointment appointment = createAppointment(
            entry,
            entry.getAppointmentDate(),
            LocalTime.of(13, 45),
            LocalTime.of(14, 0),
            "BOOKED"
        );

        stubEligibleSlot(entry);

        Mockito.when(
            appointmentBookingService.getAppointmentsByCustomerId(
                entry.getCustomerId()
            )
        ).thenReturn(List.of(appointment));

        Mockito.when(waitlistRepository.save(entry))
            .thenReturn(entry);

        WaitlistEntry result = waitlistService.joinWaitlist(entry);

        assertNotNull(result);
        assertEquals("WAITING", result.getStatus());

        Mockito.verify(waitlistRepository).save(entry);
    }

    // Test 13: Ignore cancelled appointments
    @Test
    void joinWaitlist_cancelledAppointment_savesEntry() {
        WaitlistEntry entry = createValidEntry();

        Appointment appointment = createAppointment(
            entry,
            entry.getAppointmentDate(),
            LocalTime.of(14, 0),
            LocalTime.of(14, 15),
            "CANCELLED"
        );

        stubEligibleSlot(entry);

        Mockito.when(
            appointmentBookingService.getAppointmentsByCustomerId(
                entry.getCustomerId()
            )
        ).thenReturn(List.of(appointment));

        Mockito.when(waitlistRepository.save(entry))
            .thenReturn(entry);

        WaitlistEntry result = waitlistService.joinWaitlist(entry);

        assertNotNull(result);
        assertEquals("WAITING", result.getStatus());

        Mockito.verify(waitlistRepository).save(entry);
    }

    // Test 14: Allow appointments on different dates
    @Test
    void joinWaitlist_differentDate_savesEntry() {
        WaitlistEntry entry = createValidEntry();

        Appointment appointment = createAppointment(
            entry,
            entry.getAppointmentDate().plusDays(1),
            LocalTime.of(14, 0),
            LocalTime.of(14, 15),
            "BOOKED"
        );

        stubEligibleSlot(entry);

        Mockito.when(
            appointmentBookingService.getAppointmentsByCustomerId(
                entry.getCustomerId()
            )
        ).thenReturn(List.of(appointment));

        Mockito.when(waitlistRepository.save(entry))
            .thenReturn(entry);

        WaitlistEntry result = waitlistService.joinWaitlist(entry);

        assertNotNull(result);
        assertEquals("WAITING", result.getStatus());

        Mockito.verify(waitlistRepository).save(entry);
    }

    // Test 15: Leaving notified waitlist releases offer for next customer
    @Test
    void leaveWaitlist_notifiedCustomer_triggersAutomaticHandoff() {
        WaitlistEntry entry = createValidEntry();
        entry.setWaitlistId(7L);
        entry.setStatus("NOTIFIED");

        Mockito.when(waitlistRepository.findById(7L))
            .thenReturn(Optional.of(entry));

        waitlistService.leaveWaitlist(7L, entry.getCustomerId());

        Mockito.verify(waitlistRepository).delete(entry);
        Mockito.verify(waitlistRepository).flush();
        Mockito.verify(staffWaitlistService)
            .autoNotifyForDate(entry.getAppointmentDate());
    }

    // Test 16: Customers cannot remove another customer's waitlist entry
    @Test
    void leaveWaitlist_otherCustomer_throwsException() {
        WaitlistEntry entry = createValidEntry();
        entry.setWaitlistId(7L);
        entry.setStatus("NOTIFIED");

        Mockito.when(waitlistRepository.findById(7L))
            .thenReturn(Optional.of(entry));

        assertThrows(IllegalArgumentException.class,
            () -> waitlistService.leaveWaitlist(7L, 99L));

        Mockito.verify(waitlistRepository, Mockito.never())
            .delete(Mockito.any(WaitlistEntry.class));
        Mockito.verifyNoInteractions(staffWaitlistService);
    }

    // Test 17: Booked waitlist entries remain in customer's history
    @Test
    void leaveWaitlist_bookedEntry_cannotBeRemoved() {
        WaitlistEntry entry = createValidEntry();
        entry.setWaitlistId(7L);
        entry.setStatus("BOOKED");

        Mockito.when(waitlistRepository.findById(7L))
            .thenReturn(Optional.of(entry));

        assertThrows(IllegalStateException.class,
            () -> waitlistService.leaveWaitlist(7L, entry.getCustomerId()));

        Mockito.verify(waitlistRepository, Mockito.never())
            .delete(Mockito.any(WaitlistEntry.class));
        Mockito.verifyNoInteractions(staffWaitlistService);
    }

    // Helper: Create a valid waitlist entry
    private WaitlistEntry createValidEntry() {
        WaitlistEntry entry = new WaitlistEntry();

        entry.setCustomerId(1L);
        entry.setServiceId(1L);
        entry.setAppointmentDate(
            LocalDate.now(ZoneId.of("America/Vancouver")).plusDays(1)
        );
        entry.setStartTime(LocalTime.of(14, 0));
        entry.setEndTime(LocalTime.of(14, 15));

        return entry;
    }

    // Helper: Create existing customer appointment
    private Appointment createAppointment(
            WaitlistEntry entry,
            LocalDate date,
            LocalTime startTime,
            LocalTime endTime,
            String status) {

        Appointment appointment = new Appointment();

        appointment.setCustomerId(entry.getCustomerId());
        appointment.setServiceId(entry.getServiceId());
        appointment.setAppointmentDate(date);
        appointment.setStartTime(startTime);
        appointment.setEndTime(endTime);
        appointment.setStatus(status);

        return appointment;
    }

    // Helper: Mark slot as eligible for waitlisting
    private void stubEligibleSlot(WaitlistEntry entry) {
        Mockito.when(
            appointmentBookingService.isWaitlistEligibleSlot(
                entry.getServiceId(),
                entry.getAppointmentDate(),
                entry.getStartTime(),
                entry.getEndTime()
            )
        ).thenReturn(true);
    }

    @Test
    void joinWaitlist_clearsCustomerSuppliedNotificationMetadata() {
        WaitlistEntry entry = createValidEntry();
        entry.setWaitlistId(88L);
        entry.setStatus("NOTIFIED");
        entry.setSkipReason("Customer declined");
        entry.setNotifiedAt(java.time.LocalDateTime.of(2026, 1, 1, 10, 0));

        stubEligibleSlot(entry);
        Mockito.when(waitlistRepository.save(entry)).thenReturn(entry);

        WaitlistEntry result = waitlistService.joinWaitlist(entry);

        assertNull(result.getWaitlistId());
        assertEquals("WAITING", result.getStatus());
        assertNull(result.getSkipReason());
        assertNull(result.getNotifiedAt());
        Mockito.verify(waitlistRepository).save(entry);
    }
}