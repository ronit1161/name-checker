package com.usernamechecker.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.usernamechecker.exception.GlobalExceptionHandler;
import com.usernamechecker.service.UsernameAvailabilityResult;
import com.usernamechecker.service.UsernameAvailabilityService;
import com.usernamechecker.validation.UsernameValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UsernameAvailabilityController.class)
@Import(GlobalExceptionHandler.class)
class UsernameAvailabilityControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UsernameAvailabilityService availabilityService;

    @Test
    void availableUsernameReturnsOriginalInputAndTrue() throws Exception {
        when(availabilityService.checkAvailability("Rohan123"))
                .thenReturn(new UsernameAvailabilityResult(true));

        mockMvc.perform(get("/api/v1/usernames/availability").param("username", "Rohan123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("Rohan123"))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(header().string("X-Username-Availability-Source", "DATABASE"))
                .andExpect(header().string("X-Username-Database-Queried", "true"));

        verify(availabilityService).checkAvailability("Rohan123");
    }

    @Test
    void registeredUsernameReturnsFalse() throws Exception {
        when(availabilityService.checkAvailability("ROHAN123"))
                .thenReturn(new UsernameAvailabilityResult(false));

        mockMvc.perform(get("/api/v1/usernames/availability").param("username", "ROHAN123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ROHAN123"))
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void invalidUsernameReturnsBadRequest() throws Exception {
        when(availabilityService.checkAvailability("abc"))
                .thenThrow(new UsernameValidationException("internal validator detail"));

        mockMvc.perform(get("/api/v1/usernames/availability").param("username", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_USERNAME"))
                .andExpect(jsonPath("$.message")
                        .value("Username must contain 4 to 16 ASCII letters or digits."));
    }

    @Test
    void missingUsernameReturnsBadRequestWithoutCallingService() throws Exception {
        mockMvc.perform(get("/api/v1/usernames/availability"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("MISSING_PARAMETER"));

        verifyNoInteractions(availabilityService);
    }

    @Test
    void blankUsernameReturnsBadRequest() throws Exception {
        when(availabilityService.checkAvailability(""))
                .thenThrow(new UsernameValidationException("Username must not be null or blank"));

        mockMvc.perform(get("/api/v1/usernames/availability").param("username", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_USERNAME"));
    }

    @Test
    void unexpectedExceptionReturnsGenericInternalServerError() throws Exception {
        when(availabilityService.checkAvailability("Rohan123"))
                .thenThrow(new IllegalStateException("sensitive SQL or infrastructure details"));

        mockMvc.perform(get("/api/v1/usernames/availability").param("username", "Rohan123"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("$.message").value("An unexpected server error occurred."))
                .andExpect(content().string(not(containsString("sensitive SQL or infrastructure details"))));
    }
}
