
package com.cmpt276.frasercare.service;

import com.cmpt276.frasercare.dto.PickupResponse;
import com.cmpt276.frasercare.repository.AppointmentRepository;
import com.cmpt276.frasercare.repository.PickupRequestRepository;
import com.cmpt276.frasercare.repository.WaitlistRepository;
import com.cmpt276.frasercare.service.StaffCustomerService.WaitlistSummary;
//import com.cmpt276.frasercare.repository.WaitlistRepository;
import com.cmpt276.frasercare.repository.PharmacyServiceRepository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class StaffCustomerService {

    private final JdbcTemplate jdbc;
    private final AppointmentRepository appointmentRepository;
    //private final WaitlistRepository waitlistRepository;
    private final WaitlistService waitlistService;
    private final PickupRequestRepository pickupRepository;
    private final PharmacyServiceRepository pharmacyServiceRepository;

    public StaffCustomerService(
            JdbcTemplate jdbc,
            AppointmentRepository appointmentRepository,
            //WaitlistRepository waitlistRepository,
            WaitlistService waitlistService,
            PickupRequestRepository pickupRepository,
            PharmacyServiceRepository pharmacyServiceRepository) {

        this.jdbc = jdbc;
        this.appointmentRepository = appointmentRepository;
        //this.waitlistRepository = waitlistRepository;
        this.waitlistService = waitlistService;
        this.pickupRepository = pickupRepository;
        this.pharmacyServiceRepository = pharmacyServiceRepository;
    }

    public record CustomerSummary(
            Long customerId,
            String fullName,
            String email) {}

    public record AppointmentSummary(
            String serviceName,
            LocalDate appointmentDate,
            LocalTime startTime,
            LocalTime endTime,
            String status) {}

    public record WaitlistSummary(
            String serviceName,
            LocalDate appointmentDate,
            LocalTime startTime,
            String status,
            Integer queuePosition) {}

    public record CustomerDetails(
            CustomerSummary customer,
            List<AppointmentSummary> appointments,
            List<WaitlistSummary> waitlists,
            List<PickupResponse> pickups) {}

    // Search customers by name or email
    public List<CustomerSummary> searchCustomers(String query) {

        if (query == null || query.isBlank()) {
            return List.of();
        }

        String search = query.trim();

        if (search.length() > 255) {
            throw new IllegalArgumentException("Search is too long.");
        }

        return jdbc.query("""
            SELECT u.user_id, u.full_name, u.username
            FROM auth_users u
            WHERE EXISTS (
                SELECT 1
                FROM auth_authorities a
                WHERE a.username = u.username
                AND a.authority = 'ROLE_CUSTOMER'
            )
            AND (
                STRPOS(LOWER(COALESCE(u.full_name, '')), LOWER(?)) > 0
                OR STRPOS(LOWER(u.username), LOWER(?)) > 0
            )
            ORDER BY u.full_name, u.username
            LIMIT 50
            """,
            (rs, rowNum) -> new CustomerSummary(
                rs.getLong("user_id"),
                rs.getString("full_name"),
                rs.getString("username")
            ),
            search, search
        );
    }

    // Retrieve information for one customer
    public Optional<CustomerDetails> getCustomerDetails(Long customerId) {

        List<CustomerSummary> customers = jdbc.query("""
            SELECT u.user_id, u.full_name, u.username
            FROM auth_users u
            WHERE u.user_id = ?
            AND EXISTS (
                SELECT 1
                FROM auth_authorities a
                WHERE a.username = u.username
                AND a.authority = 'ROLE_CUSTOMER'
            )
            """,
            (rs, rowNum) -> new CustomerSummary(
                rs.getLong("user_id"),
                rs.getString("full_name"),
                rs.getString("username")
            ),
            customerId
        );

        if (customers.isEmpty()) {
            return Optional.empty();
        }

        CustomerSummary customer = customers.get(0);

        LocalDateTime now = LocalDateTime.now(
                ZoneId.of("America/Vancouver"));

        // Retrieve upcoming booked appointments
        var appointments = appointmentRepository
                .findByCustomerIdOrderByAppointmentDateAscStartTimeAsc(
                        customerId)
                .stream()
                .filter(a -> "BOOKED".equalsIgnoreCase(a.getStatus()))
                .filter(a -> !LocalDateTime.of(
                        a.getAppointmentDate(),
                        a.getStartTime()).isBefore(now))
                .toList();

        // Retrieve waitlists and pickups
        var waitlists = waitlistService
        .getCustomerWaitlists(customerId)
        .stream()
        .filter(w -> "WAITING".equals(w.getStatus())
                || "NOTIFIED".equals(w.getStatus()))
        .toList();

        var pickups = pickupRepository
                .findByCustomerIdOrderByCreatedAtDesc(customerId);

        // Retrieve service names
        Set<Long> serviceIds = new HashSet<>();

        appointments.forEach(a -> serviceIds.add(a.getServiceId()));
        waitlists.forEach(w -> serviceIds.add(w.getServiceId()));

        serviceIds.remove(null);

        Map<Long, String> serviceNames = new HashMap<>();

        pharmacyServiceRepository.findAllById(serviceIds)
                .forEach(service -> serviceNames.put(
                        service.getServiceId(),
                        service.getName()));

        List<AppointmentSummary> appointmentResults =
                appointments.stream()
                .map(a -> new AppointmentSummary(
                        serviceNames.getOrDefault(
                                a.getServiceId(), "Unknown service"),
                        a.getAppointmentDate(),
                        a.getStartTime(),
                        a.getEndTime(),
                        a.getStatus()))
                .toList();

        List<WaitlistSummary> waitlistResults =
                waitlists.stream()
                .map(w -> new WaitlistSummary(
                        serviceNames.getOrDefault(
                                w.getServiceId(), "Unknown service"),
                        w.getAppointmentDate(),
                        w.getStartTime(),
                        w.getStatus(),
                        w.getQueuePosition()))
                .toList();

        List<PickupResponse> pickupResults =
                pickups.stream()
                .map(p -> PickupResponse.from(
                        p, customer.fullName()))
                .toList();

        return Optional.of(new CustomerDetails(
                customer,
                appointmentResults,
                waitlistResults,
                pickupResults
        ));
    }
}
