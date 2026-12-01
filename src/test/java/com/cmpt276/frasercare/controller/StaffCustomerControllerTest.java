
package com.cmpt276.frasercare.controller;

import com.cmpt276.frasercare.service.StaffCustomerService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StaffCustomerControllerTest {

    private StaffCustomerService service;
    private StaffCustomerController controller;

    @BeforeEach
    void setUp() {
        service = mock(StaffCustomerService.class);
        controller = new StaffCustomerController(service);
    }

    private Authentication user(String role) {
        return new UsernamePasswordAuthenticationToken(
                "test@example.com",
                "password",
                AuthorityUtils.createAuthorityList(role)
        );
    }

    @Test
    void staffCanSearchCustomers() {
        var customer = new StaffCustomerService.CustomerSummary(
                3L, "Test Customer", "customer@example.com"
        );

        when(service.searchCustomers("Test"))
                .thenReturn(List.of(customer));

        var response = controller.searchCustomers(
                "Test", user("ROLE_STAFF")
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(customer), response.getBody());

        verify(service).searchCustomers("Test");
    }

    @Test
    void adminCanSearchCustomers() {
        when(service.searchCustomers("Test"))
                .thenReturn(List.of());

        var response = controller.searchCustomers(
                "Test", user("ROLE_ADMIN")
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(service).searchCustomers("Test");
    }

    @Test
    void customerCannotSearchCustomers() {
        var response = controller.searchCustomers(
                "Test", user("ROLE_CUSTOMER")
        );

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void unauthenticatedUserCannotSearch() {
        var response = controller.searchCustomers("Test", null);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void staffCanViewCustomerDetails() {
        var customer = new StaffCustomerService.CustomerSummary(
                3L, "Test Customer", "customer@example.com"
        );

        var details = new StaffCustomerService.CustomerDetails(
                customer, List.of(), List.of(), List.of()
        );

        when(service.getCustomerDetails(3L))
                .thenReturn(Optional.of(details));

        var response = controller.getCustomerDetails(
                3L, user("ROLE_STAFF")
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(details, response.getBody());
    }

    @Test
    void customerCannotViewCustomerDetails() {
        var response = controller.getCustomerDetails(
                3L, user("ROLE_CUSTOMER")
        );

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void missingCustomerReturnsNotFound() {
        when(service.getCustomerDetails(999L))
                .thenReturn(Optional.empty());

        var response = controller.getCustomerDetails(
                999L, user("ROLE_STAFF")
        );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }

    @Test
    void invalidCustomerIdIsRejected() {
        var response = controller.getCustomerDetails(
                -1L, user("ROLE_STAFF")
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(service);
    }
}
