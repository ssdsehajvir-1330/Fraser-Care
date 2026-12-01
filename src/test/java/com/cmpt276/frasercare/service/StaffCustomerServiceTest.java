package com.cmpt276.frasercare.service;

import com.cmpt276.frasercare.model.Appointment;
import com.cmpt276.frasercare.model.WaitlistEntry;
import com.cmpt276.frasercare.model.PharmacyService;
import com.cmpt276.frasercare.model.PickupRequest;
import com.cmpt276.frasercare.dto.PickupResponse;
import com.cmpt276.frasercare.repository.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class StaffCustomerServiceTest {

    private JdbcTemplate jdbc;
    private AppointmentRepository appointments;
    //private WaitlistRepository waitlists;
    private WaitlistService waitlists;
    private PickupRequestRepository pickups;
    private PharmacyServiceRepository pharmacyServices;
    private StaffCustomerService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        appointments = mock(AppointmentRepository.class);
        //waitlists = mock(WaitlistRepository.class);
        waitlists = mock(WaitlistService.class);
        pickups = mock(PickupRequestRepository.class);
        pharmacyServices = mock(PharmacyServiceRepository.class);

        service = new StaffCustomerService(
                jdbc,
                appointments,
                waitlists,
                pickups,
                pharmacyServices
        );
    }

    @Test
    void searchByNameReturnsCustomers() {
        var customer = new StaffCustomerService.CustomerSummary(
                3L, "Test Customer", "customer@example.com"
        );

        when(jdbc.query(
                anyString(),
                ArgumentMatchers
                    .<RowMapper<StaffCustomerService.CustomerSummary>>any(),
                eq("Test"), eq("Test")
        )).thenReturn(List.of(customer));

        assertEquals(
                List.of(customer),
                service.searchCustomers("Test")
        );
    }

    @Test
    void searchByEmailReturnsCustomers() {
        var customer = new StaffCustomerService.CustomerSummary(
                3L, "Test Customer", "customer@example.com"
        );

        when(jdbc.query(
                anyString(),
                ArgumentMatchers
                    .<RowMapper<StaffCustomerService.CustomerSummary>>any(),
                eq("customer@example.com"),
                eq("customer@example.com")
        )).thenReturn(List.of(customer));

        assertEquals(
                List.of(customer),
                service.searchCustomers("customer@example.com")
        );
    }

    @Test
    void emptySearchReturnsNoCustomers() {
        assertTrue(service.searchCustomers("").isEmpty());
        assertTrue(service.searchCustomers("   ").isEmpty());

        verifyNoInteractions(jdbc);
    }

    @Test
    void unmatchedSearchReturnsEmptyList() {
        when(jdbc.query(
                anyString(),
                ArgumentMatchers
                    .<RowMapper<StaffCustomerService.CustomerSummary>>any(),
                eq("xyz123"), eq("xyz123")
        )).thenReturn(List.of());

        assertTrue(
                service.searchCustomers("xyz123").isEmpty()
        );
    }

    @Test
    void missingCustomerReturnsEmpty() {
        when(jdbc.query(
                anyString(),
                ArgumentMatchers
                    .<RowMapper<StaffCustomerService.CustomerSummary>>any(),
                eq(999L)
        )).thenReturn(List.of());

        assertTrue(service.getCustomerDetails(999L).isEmpty());

        verifyNoInteractions(appointments, waitlists, pickups);
    }

    @Test
    void customerDetailsReturnCorrectRecords() {
        Long customerId = 3L;

        LocalDate tomorrow = LocalDate.now(
                ZoneId.of("America/Vancouver")
        ).plusDays(1);

        var customer = new StaffCustomerService.CustomerSummary(
                customerId, "Test Customer", "customer@example.com"
        );

        when(jdbc.query(
                anyString(),
                ArgumentMatchers
                    .<RowMapper<StaffCustomerService.CustomerSummary>>any(),
                eq(customerId)
        )).thenReturn(List.of(customer));

        // Upcoming appointment
        Appointment appointment = mock(Appointment.class);

        when(appointment.getStatus()).thenReturn("BOOKED");
        when(appointment.getAppointmentDate()).thenReturn(tomorrow);
        when(appointment.getStartTime()).thenReturn(LocalTime.of(10, 0));
        when(appointment.getEndTime()).thenReturn(LocalTime.of(10, 30));
        when(appointment.getServiceId()).thenReturn(1L);

        // Cancelled appointment
        Appointment cancelled = mock(Appointment.class);
        when(cancelled.getStatus()).thenReturn("CANCELLED");

        // Past appointment
        Appointment past = mock(Appointment.class);
        when(past.getStatus()).thenReturn("BOOKED");
        when(past.getAppointmentDate()).thenReturn(tomorrow.minusDays(2));
        when(past.getStartTime()).thenReturn(LocalTime.of(10, 0));

        when(appointments
                .findByCustomerIdOrderByAppointmentDateAscStartTimeAsc(
                        customerId))
                .thenReturn(List.of(appointment, cancelled, past));

        // Waitlist
        WaitlistEntry waitlist = mock(WaitlistEntry.class);

        when(waitlist.getServiceId()).thenReturn(1L);
        when(waitlist.getAppointmentDate()).thenReturn(tomorrow);
        when(waitlist.getStartTime()).thenReturn(LocalTime.of(11, 0));
        when(waitlist.getStatus()).thenReturn("WAITING");
        when(waitlist.getQueuePosition()).thenReturn(2);

        when(waitlists.getCustomerWaitlists(customerId))
        .thenReturn(List.of(waitlist));

        // Pickup
        PickupRequest pickup = mock(PickupRequest.class);
        PickupResponse pickupResponse = mock(PickupResponse.class);

        when(pickups.findByCustomerIdOrderByCreatedAtDesc(customerId))
                .thenReturn(List.of(pickup));

        // Pharmacy service
        PharmacyService pharmacy = mock(PharmacyService.class);

        when(pharmacy.getServiceId()).thenReturn(1L);
        when(pharmacy.getName()).thenReturn("Flu Vaccination");

        when(pharmacyServices.findAllById(Set.of(1L)))
                .thenReturn(List.of(pharmacy));

        try (var mapper = mockStatic(PickupResponse.class)) {
            mapper.when(() -> PickupResponse.from(
                    pickup, customer.fullName()
            )).thenReturn(pickupResponse);

            var result = service.getCustomerDetails(customerId)
                    .orElseThrow();

            assertEquals(customer, result.customer());

            assertEquals(1, result.appointments().size());
            assertEquals(
                    "Flu Vaccination",
                    result.appointments().get(0).serviceName()
            );

            assertEquals(1, result.waitlists().size());
            assertEquals(
                    2, result.waitlists().get(0).queuePosition()
            );

            assertEquals(
                    List.of(pickupResponse), result.pickups()
            );
        }

        verify(appointments)
                .findByCustomerIdOrderByAppointmentDateAscStartTimeAsc(
                        customerId);

        verify(waitlists).getCustomerWaitlists(customerId);

        verify(pickups)
                .findByCustomerIdOrderByCreatedAtDesc(customerId);
    }
}
