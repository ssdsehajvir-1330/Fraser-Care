package com.cmpt276.frasercare.controller;

import com.cmpt276.frasercare.model.PharmacyService;
import com.cmpt276.frasercare.service.PharmacyCatalogService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PharmacyServiceControllerTest {

    private final PharmacyCatalogService pharmacyCatalogService =
            mock(PharmacyCatalogService.class);

    private final PharmacyServiceController controller =
            new PharmacyServiceController(pharmacyCatalogService);

    @Test
    void returnsServiceInformationForValidId() {

        PharmacyService service = new PharmacyService(
                "Flu Vaccination",
                "Seasonal influenza vaccination",
                15
        );

        service.setServiceId(1L);
        service.setWhoItsFor("People seeking a seasonal flu vaccination.");
        service.setWhatToBring("Health card and vaccination records, if available.");

        when(pharmacyCatalogService.getServiceById(1L))
                .thenReturn(Optional.of(service));

        ResponseEntity<PharmacyService> response =
                controller.getServiceById(1L);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());

        assertEquals(1L, response.getBody().getServiceId());
        assertEquals("Flu Vaccination", response.getBody().getName());
        assertEquals("Seasonal influenza vaccination",
                response.getBody().getDescription());
        assertEquals(15, response.getBody().getDurationMinutes());
        assertEquals("People seeking a seasonal flu vaccination.",
                response.getBody().getWhoItsFor());
        assertEquals("Health card and vaccination records, if available.",
                response.getBody().getWhatToBring());

        verify(pharmacyCatalogService).getServiceById(1L);
    }

    @Test
    void returnsNotFoundForMissingServiceId() {

        when(pharmacyCatalogService.getServiceById(999L))
                .thenReturn(Optional.empty());

        ResponseEntity<PharmacyService> response =
                controller.getServiceById(999L);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertNull(response.getBody());

        verify(pharmacyCatalogService).getServiceById(999L);
    }
}