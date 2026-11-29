package com.usernamechecker.controller;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.usernamechecker.dto.UsernameCheckResponse;
import com.usernamechecker.exception.GlobalExceptionHandler;
import com.usernamechecker.service.UsernameService;
import com.usernamechecker.validation.UsernameFormatValidator;
import com.usernamechecker.config.WebConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@WebMvcTest(UsernameController.class)
@Import({GlobalExceptionHandler.class, UsernameFormatValidator.class, WebConfig.class})
class UsernameControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UsernameService usernameService;

    @Test
    void returnsUnavailableResponseForExistingUsername() throws Exception {
        when(usernameService.checkAvailability("ronit"))
                .thenReturn(new UsernameCheckResponse("ronit", false, "Username is already taken", 1.25));

        mockMvc.perform(get("/api/v1/usernames/check").param("username", "ronit"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.username").value("ronit"))
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.responseTimeMs").value(1.25));

        verify(usernameService).checkAvailability("ronit");
    }

    @Test
    void returnsAvailableResponseForMissingUsername() throws Exception {
        when(usernameService.checkAvailability("ronit123"))
                .thenReturn(new UsernameCheckResponse("ronit123", true, "Username is available", 0.75));

        mockMvc.perform(get("/api/v1/usernames/check").param("username", "ronit123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.message").value("Username is available"));
    }

    @Test
    void preservesCaseForRonitAndRonitLowercase() throws Exception {
        when(usernameService.checkAvailability("Ronit"))
                .thenReturn(new UsernameCheckResponse("Ronit", false, "Username is already taken", 0.4));
        when(usernameService.checkAvailability("ronit"))
                .thenReturn(new UsernameCheckResponse("ronit", true, "Username is available", 0.3));

        mockMvc.perform(get("/api/v1/usernames/check").param("username", "Ronit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
        mockMvc.perform(get("/api/v1/usernames/check").param("username", "ronit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true));

        verify(usernameService).checkAvailability("Ronit");
        verify(usernameService).checkAvailability("ronit");
    }

    @Test
    void rejectsEmptyUsername() throws Exception {
        mockMvc.perform(get("/api/v1/usernames/check").param("username", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid username"));

        verifyNoInteractions(usernameService);
    }

    @Test
    void rejectsMissingUsernameParameter() throws Exception {
        mockMvc.perform(get("/api/v1/usernames/check"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The username query parameter is required"));

        verifyNoInteractions(usernameService);
    }

    @Test
    void rejectsSpecialCharacters() throws Exception {
        mockMvc.perform(get("/api/v1/usernames/check").param("username", "ronit@123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid username"));

        verifyNoInteractions(usernameService);
    }

    @Test
    void acceptsConfiguredMaximumAndRejectsOneCharacterMore() throws Exception {
        String maxLengthUsername = "a".repeat(64);
        when(usernameService.checkAvailability(maxLengthUsername))
                .thenReturn(new UsernameCheckResponse(maxLengthUsername, true, "Username is available", 0.5));

        mockMvc.perform(get("/api/v1/usernames/check").param("username", maxLengthUsername))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/usernames/check").param("username", maxLengthUsername + "a"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void convertsDatabaseFailureToGenericServerError() throws Exception {
        when(usernameService.checkAvailability("ronit"))
                .thenThrow(new DataAccessResourceFailureException("database unavailable"));

        mockMvc.perform(get("/api/v1/usernames/check").param("username", "ronit"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("Unable to check username availability"));
    }
}
