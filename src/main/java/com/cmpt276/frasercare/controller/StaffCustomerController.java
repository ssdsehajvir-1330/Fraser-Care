
package com.cmpt276.frasercare.controller;

import com.cmpt276.frasercare.service.StaffCustomerService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/staff/customers")
public class StaffCustomerController {

    private final StaffCustomerService staffCustomerService;

    public StaffCustomerController(
            StaffCustomerService staffCustomerService) {
        this.staffCustomerService = staffCustomerService;
    }

    private boolean isStaff(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.getAuthorities().stream()
                .anyMatch(authority ->
                        "ROLE_STAFF".equals(authority.getAuthority())
                        || "ROLE_ADMIN".equals(authority.getAuthority()));
    }

    // Search customers
    @GetMapping
    public ResponseEntity<?> searchCustomers(
            @RequestParam(defaultValue = "") String query,
            Authentication authentication) {

        if (!isStaff(authentication)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Staff access required.");
        }

        try {
            return ResponseEntity.ok(
                    staffCustomerService.searchCustomers(query));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // View customer details
    @GetMapping("/{customerId}")
    public ResponseEntity<?> getCustomerDetails(
            @PathVariable Long customerId,
            Authentication authentication) {

        if (!isStaff(authentication)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body("Staff access required.");
        }

        if (customerId <= 0) {
            return ResponseEntity.badRequest()
                    .body("Invalid customer ID.");
        }

        var details = staffCustomerService
                .getCustomerDetails(customerId);

        if (details.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        return ResponseEntity.ok(details.get());
    }
}
