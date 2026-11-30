package com.cmpt276.frasercare.service;

import com.cmpt276.frasercare.dto.StaffAppointmentResponse;
import com.cmpt276.frasercare.model.Appointment;
import com.cmpt276.frasercare.model.PharmacyService;
import com.cmpt276.frasercare.model.WaitlistEntry;
import com.cmpt276.frasercare.repository.AppointmentRepository;
import com.cmpt276.frasercare.repository.PharmacyServiceRepository;
import com.cmpt276.frasercare.repository.WaitlistRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Service
public class AppointmentBookingService {

    private final AppointmentRepository appointmentRepository;
    private final PharmacyServiceRepository pharmacyServiceRepository;
    private final WaitlistRepository waitlistRepository;
    private final StaffWaitlistService staffWaitlistService;
    private final JdbcTemplate jdbcTemplate;

    public AppointmentBookingService(
            AppointmentRepository appointmentRepository,
            PharmacyServiceRepository pharmacyServiceRepository,
            WaitlistRepository waitlistRepository,
            StaffWaitlistService staffWaitlistService,
            JdbcTemplate jdbcTemplate) {
        this.appointmentRepository = appointmentRepository;
        this.pharmacyServiceRepository = pharmacyServiceRepository;
        this.waitlistRepository = waitlistRepository;
        this.staffWaitlistService = staffWaitlistService;
        this.jdbcTemplate = jdbcTemplate;
    }

    // Coordinate booking, cancellation, and notification for a date
    private void lockAppointmentDate(LocalDate date) {
        jdbcTemplate.execute(
                "SELECT pg_advisory_xact_lock(276, " + date.toEpochDay() + ")"
        );
    }

    private boolean overlaps(LocalTime aStart, LocalTime aEnd,
                             LocalTime bStart, LocalTime bEnd) {
        return aStart.isBefore(bEnd) && aEnd.isAfter(bStart);
    }

    @Transactional
    public Appointment bookAppointment(Appointment appointment) {

        if (appointment.getCustomerId() == null ||
            appointment.getServiceId() == null ||
            appointment.getAppointmentDate() == null ||
            appointment.getStartTime() == null ||
            appointment.getEndTime() == null) {
            throw new IllegalArgumentException("Missing appointment details.");
        }

        if (appointment.getAppointmentId() != null) {
            throw new IllegalArgumentException("Appointment ID must not be provided when booking.");
        }

        if (appointment.getAppointmentDate().isBefore(LocalDate.now(ZoneId.of("America/Vancouver")))) {
            throw new IllegalArgumentException("Appointment date cannot be in the past.");
        }

        if (!appointment.getEndTime().isAfter(appointment.getStartTime())) {
            throw new IllegalArgumentException("End time must be after start time.");
        }

        PharmacyService service = pharmacyServiceRepository.findById(appointment.getServiceId())
                .orElseThrow(() -> new IllegalArgumentException("Pharmacy service not found."));

        if (!service.isActive()) {
            throw new IllegalArgumentException("Pharmacy service is not active.");
        }

        Duration duration = Duration.between(
                appointment.getStartTime(),
                appointment.getEndTime()
        );

        if (!duration.equals(Duration.ofMinutes(service.getDurationMinutes()))) {
            throw new IllegalArgumentException("Appointment duration does not match service duration.");
        }

        LocalTime openingTime = LocalTime.of(9, 0);
        LocalTime closingTime = LocalTime.of(17, 0);

        if (appointment.getStartTime().isBefore(openingTime) ||
            appointment.getEndTime().isAfter(closingTime)) {
            throw new IllegalArgumentException("Appointment must be between 9 AM and 5 PM.");
        }

        if (appointment.getStartTime().getMinute() % 15 != 0 ||
            appointment.getStartTime().getSecond() != 0 ||
            appointment.getStartTime().getNano() != 0) {
            throw new IllegalArgumentException("Appointments must start every 15 minutes.");
        }

        ZoneId timeZone = ZoneId.of("America/Vancouver");

        if (appointment.getAppointmentDate().equals(LocalDate.now(timeZone)) &&
            !appointment.getStartTime().isAfter(LocalTime.now(timeZone))) {
            throw new IllegalArgumentException("Appointment time cannot be in the past.");
        }

        // Protect date during availability and priority checks
        lockAppointmentDate(appointment.getAppointmentDate());

        boolean conflict = appointmentRepository
                .existsByAppointmentDateAndStatusAndStartTimeLessThanAndEndTimeGreaterThan(
                        appointment.getAppointmentDate(),
                        "BOOKED",
                        appointment.getEndTime(),
                        appointment.getStartTime()
                );

        if (conflict) {
            throw new IllegalStateException("This appointment time is already booked.");
        }

        // Check whether a notified customer has priority over this time
        WaitlistEntry claimedOffer = null;

        List<WaitlistEntry> entries = waitlistRepository
                .findByAppointmentDateOrderByServiceIdAscStartTimeAscJoinedAtAscWaitlistIdAsc(
                        appointment.getAppointmentDate()
                );

        for (WaitlistEntry entry : entries) {

            if (!"NOTIFIED".equals(entry.getStatus()) ||
                !overlaps(entry.getStartTime(), entry.getEndTime(),
                          appointment.getStartTime(), appointment.getEndTime())) {
                continue;
            }

            // Only customer who received notification may book exact service and time associated with offer
            boolean exactOffer =
                    entry.getCustomerId().equals(appointment.getCustomerId()) &&
                    entry.getServiceId().equals(appointment.getServiceId()) &&
                    entry.getStartTime().equals(appointment.getStartTime()) &&
                    entry.getEndTime().equals(appointment.getEndTime());

            if (!exactOffer) {
                throw new IllegalStateException(
                        "This time is reserved for a notified waitlist customer."
                );
            }

            claimedOffer = entry;
        }

        appointment.setStatus("BOOKED");

        Appointment booked = appointmentRepository.save(appointment);

        // Resolve waitlist entry after successful booking
        if (claimedOffer != null) {
            claimedOffer.setStatus("BOOKED");
            waitlistRepository.save(claimedOffer);
        }

        return booked;
    }

    public List<Appointment> getAppointmentsByCustomerId(Long customerId) {

        if (customerId == null || customerId <= 0) {
            throw new IllegalArgumentException("Invalid customer ID.");
        }

        return appointmentRepository
                .findByCustomerIdOrderByAppointmentDateAscStartTimeAsc(customerId);
    }

    @Transactional
    public Appointment cancelAppointment(Long appointmentId, Long customerId) {

        if (appointmentId == null || appointmentId <= 0 ||
            customerId == null || customerId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid appointment or customer ID."
            );
        }

        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Appointment not found."
                ));

        if (!customerId.equals(appointment.getCustomerId())) {
            throw new IllegalArgumentException(
                    "Appointment not found."
            );
        }

        if (!"BOOKED".equals(appointment.getStatus())) {
            throw new IllegalStateException(
                    "This appointment is not currently booked."
            );
        }

        ZoneId timeZone = ZoneId.of("America/Vancouver");
        LocalDate today = LocalDate.now(timeZone);
        LocalTime now = LocalTime.now(timeZone);

        if (appointment.getAppointmentDate().isBefore(today) ||
            (appointment.getAppointmentDate().equals(today) &&
             !appointment.getStartTime().isAfter(now))) {
            throw new IllegalStateException(
                    "Only future appointments can be cancelled."
            );
        }

        // Cancel and notify the next eligible customer in one transaction
        lockAppointmentDate(appointment.getAppointmentDate());

        appointment.setStatus("CANCELLED");

        Appointment cancelled = appointmentRepository.saveAndFlush(appointment);

        staffWaitlistService.autoNotifyForDate(appointment.getAppointmentDate());

        return cancelled;
    }

    public Appointment updateAppointmentStatus(Long appointmentId, String status) {

        if (appointmentId == null || appointmentId <= 0) {
            throw new IllegalArgumentException("Invalid appointment ID.");
        }

        if (!"COMPLETED".equals(status) && !"NO_SHOW".equals(status)) {
            throw new IllegalArgumentException("Invalid appointment status.");
        }

        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Appointment not found."
                ));

        if (!"BOOKED".equals(appointment.getStatus())) {
            throw new IllegalStateException(
                    "This appointment is not currently booked."
            );
        }

        ZoneId timeZone = ZoneId.of("America/Vancouver");
        LocalDate today = LocalDate.now(timeZone);
        LocalTime now = LocalTime.now(timeZone);

        if (appointment.getAppointmentDate().isAfter(today) ||
            (appointment.getAppointmentDate().equals(today) &&
             appointment.getEndTime().isAfter(now))) {
            throw new IllegalStateException(
                    "Only past appointments can be marked as completed or no-show."
            );
        }

        appointment.setStatus(status);

        return appointmentRepository.save(appointment);
    }

    public List<LocalTime> getAvailableStartTimes(Long serviceId, LocalDate date) {

        if (serviceId == null || serviceId <= 0 || date == null) {
            throw new IllegalArgumentException("Invalid service ID or date.");
        }

        ZoneId timeZone = ZoneId.of("America/Vancouver");
        LocalDate today = LocalDate.now(timeZone);

        if (date.isBefore(today)) {
            throw new IllegalArgumentException("Date cannot be in the past.");
        }

        PharmacyService service = pharmacyServiceRepository.findById(serviceId)
                .orElseThrow(() -> new IllegalArgumentException("Pharmacy service not found."));

        if (!service.isActive()) {
            throw new IllegalArgumentException("Pharmacy service is not active.");
        }

        List<Appointment> bookedAppointments =
                appointmentRepository.findByAppointmentDateAndStatus(date, "BOOKED");

        // Hide appointments protected by active notifications
        List<WaitlistEntry> notifiedEntries = waitlistRepository
                .findByAppointmentDateOrderByServiceIdAscStartTimeAscJoinedAtAscWaitlistIdAsc(date)
                .stream()
                .filter(entry -> "NOTIFIED".equals(entry.getStatus()))
                .toList();

        List<LocalTime> availableTimes = new ArrayList<>();

        LocalTime openingTime = LocalTime.of(9, 0);
        LocalTime closingTime = LocalTime.of(17, 0);

        for (LocalTime start = openingTime;
             !start.plusMinutes(service.getDurationMinutes()).isAfter(closingTime);
             start = start.plusMinutes(15)) {

            LocalTime end = start.plusMinutes(service.getDurationMinutes());

            if (date.equals(today) && !start.isAfter(LocalTime.now(timeZone))) {
                continue;
            }

            boolean conflict = false;

            for (Appointment booked : bookedAppointments) {
                if (start.isBefore(booked.getEndTime()) &&
                    end.isAfter(booked.getStartTime())) {
                    conflict = true;
                    break;
                }
            }

            if (!conflict) {
                for (WaitlistEntry entry : notifiedEntries) {
                    if (overlaps(start, end, entry.getStartTime(), entry.getEndTime())) {
                        conflict = true;
                        break;
                    }
                }
            }

            if (!conflict) {
                availableTimes.add(start);
            }
        }

        return availableTimes;
    }

    public boolean isWaitlistEligibleSlot(
            Long serviceId,
            LocalDate date,
            LocalTime startTime,
            LocalTime endTime) {

        if (serviceId == null || serviceId <= 0 ||
            date == null || startTime == null || endTime == null) {
            throw new IllegalArgumentException(
                    "Missing or invalid appointment details."
            );
        }

        ZoneId timeZone = ZoneId.of("America/Vancouver");
        LocalDate today = LocalDate.now(timeZone);

        if (date.isBefore(today)) {
            throw new IllegalArgumentException(
                    "Appointment date cannot be in the past."
            );
        }

        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException(
                    "End time must be after start time."
            );
        }

        PharmacyService service = pharmacyServiceRepository.findById(serviceId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Pharmacy service not found."
                ));

        if (!service.isActive()) {
            throw new IllegalArgumentException(
                    "Pharmacy service is not active."
            );
        }

        Duration duration = Duration.between(startTime, endTime);

        if (!duration.equals(Duration.ofMinutes(service.getDurationMinutes()))) {
            throw new IllegalArgumentException(
                    "Appointment duration does not match service duration."
            );
        }

        LocalTime openingTime = LocalTime.of(9, 0);
        LocalTime closingTime = LocalTime.of(17, 0);

        if (startTime.isBefore(openingTime) ||
            endTime.isAfter(closingTime)) {
            throw new IllegalArgumentException(
                    "Appointment must be between 9 AM and 5 PM."
            );
        }

        if (startTime.getMinute() % 15 != 0 ||
            startTime.getSecond() != 0 ||
            startTime.getNano() != 0) {
            throw new IllegalArgumentException(
                    "Appointments must start every 15 minutes."
            );
        }

        if (date.equals(today) &&
            !startTime.isAfter(LocalTime.now(timeZone))) {
            throw new IllegalArgumentException(
                    "Appointment time cannot be in the past."
            );
        }

        boolean booked = appointmentRepository
                .existsByAppointmentDateAndStatusAndStartTimeLessThanAndEndTimeGreaterThan(
                        date,
                        "BOOKED",
                        endTime,
                        startTime
                );

        if (booked) {
            return true;
        }

        // Notified offer blocks normal booking, must allow others to join waitlist
        return waitlistRepository
                .findByAppointmentDateOrderByServiceIdAscStartTimeAscJoinedAtAscWaitlistIdAsc(date)
                .stream()
                .anyMatch(entry ->
                        "NOTIFIED".equals(entry.getStatus()) &&
                        overlaps(startTime, endTime, entry.getStartTime(), entry.getEndTime())
                );
    }

    public List<StaffAppointmentResponse> getStaffAppointmentsByDate(LocalDate date) {

        if (date == null) {
            throw new IllegalArgumentException("Appointment date is required.");
        }

        List<Appointment> appointments =
                appointmentRepository.findByAppointmentDateOrderByStartTimeAsc(date);

        List<StaffAppointmentResponse> responses = new ArrayList<>();

        for (Appointment appointment : appointments) {

            PharmacyService service = pharmacyServiceRepository
                    .findById(appointment.getServiceId())
                    .orElse(null);

            String serviceName = service == null ? null : service.getName();

            responses.add(new StaffAppointmentResponse(
                    appointment.getAppointmentId(),
                    appointment.getCustomerId(),
                    null,
                    appointment.getServiceId(),
                    serviceName,
                    appointment.getAppointmentDate(),
                    appointment.getStartTime(),
                    appointment.getEndTime(),
                    appointment.getStatus()
            ));
        }

        return responses;
    }
}
