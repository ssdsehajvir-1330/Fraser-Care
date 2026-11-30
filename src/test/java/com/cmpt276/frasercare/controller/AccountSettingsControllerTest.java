
package com.cmpt276.frasercare.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AccountSettingsControllerTest {

    private JdbcTemplate jdbc;
    private PasswordEncoder encoder;
    private Authentication authentication;
    private AccountSettingsController controller;

    private static final String EMAIL = "customer@example.com";
    private static final String STORED_PASSWORD = "oldHash";

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        encoder = mock(PasswordEncoder.class);
        authentication = mock(Authentication.class);

        when(authentication.getName()).thenReturn(EMAIL);

        controller = new AccountSettingsController(jdbc, encoder);
    }

    // Test 1: Valid name update
    @Test
    void validNameUpdate() {
        when(jdbc.update(
                "UPDATE auth_users SET full_name = ? WHERE username = ?",
                "Jane Smith", EMAIL
        )).thenReturn(1);

        ResponseEntity<String> response = controller.updateProfile(
                new AccountSettingsController.ProfileUpdate("Jane Smith"),
                authentication
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());

        verify(jdbc).update(
                "UPDATE auth_users SET full_name = ? WHERE username = ?",
                "Jane Smith", EMAIL
        );
    }

    // Test 2: Invalid name
    @Test
    void invalidNameRejected() {
        ResponseEntity<String> response = controller.updateProfile(
                new AccountSettingsController.ProfileUpdate("Jane123"),
                authentication
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());

        verifyNoInteractions(jdbc);
    }

    // Test 3: Incorrect current password
    @Test
    void incorrectCurrentPasswordRejected() {
        when(jdbc.queryForObject(
                "SELECT password FROM auth_users WHERE username = ?",
                String.class, EMAIL
        )).thenReturn(STORED_PASSWORD);

        when(encoder.matches("WrongPassword", STORED_PASSWORD))
                .thenReturn(false);

        ResponseEntity<String> response = controller.changePassword(
                new AccountSettingsController.PasswordUpdate(
                        "WrongPassword",
                        "NewPassword123",
                        "NewPassword123"
                ),
                authentication
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());

        verify(jdbc).queryForObject(
                "SELECT password FROM auth_users WHERE username = ?",
                String.class, EMAIL
        );

        verifyNoMoreInteractions(jdbc);
    }

    // Test 4: New passwords do not match
    @Test
    void mismatchedPasswordsRejected() {
        ResponseEntity<String> response = controller.changePassword(
                new AccountSettingsController.PasswordUpdate(
                        "OldPassword123",
                        "NewPassword123",
                        "DifferentPassword123"
                ),
                authentication
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());

        verifyNoInteractions(jdbc);
    }

    // Test 5: Password shorter than 8 characters
    @Test
    void shortPasswordRejected() {
        ResponseEntity<String> response = controller.changePassword(
                new AccountSettingsController.PasswordUpdate(
                        "OldPassword123",
                        "abc123",
                        "abc123"
                ),
                authentication
        );

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());

        verifyNoInteractions(jdbc);
    }

    // Test 6: Successful password change
    @Test
    void successfulPasswordChange() {
        when(jdbc.queryForObject(
                "SELECT password FROM auth_users WHERE username = ?",
                String.class, EMAIL
        )).thenReturn(STORED_PASSWORD);

        when(encoder.matches("OldPassword123", STORED_PASSWORD))
                .thenReturn(true);

        when(encoder.matches("NewPassword123", STORED_PASSWORD))
                .thenReturn(false);

        when(encoder.encode("NewPassword123"))
                .thenReturn("newHash");

        when(jdbc.update(
                "UPDATE auth_users SET password = ? WHERE username = ? AND password = ?",
                "newHash", EMAIL, STORED_PASSWORD
        )).thenReturn(1);

        ResponseEntity<String> response = controller.changePassword(
                new AccountSettingsController.PasswordUpdate(
                        "OldPassword123",
                        "NewPassword123",
                        "NewPassword123"
                ),
                authentication
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());

        verify(encoder).encode("NewPassword123");

        verify(jdbc).update(
                "UPDATE auth_users SET password = ? WHERE username = ? AND password = ?",
                "newHash", EMAIL, STORED_PASSWORD
        );
    }
}
