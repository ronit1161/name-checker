package com.usernamechecker.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.usernamechecker.exception.GlobalExceptionHandler;
import com.usernamechecker.exception.UsernameAlreadyRegisteredException;
import com.usernamechecker.service.UserRegistrationService;
import com.usernamechecker.validation.UsernameValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserRegistrationController.class)
@Import(GlobalExceptionHandler.class)
class UserRegistrationControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserRegistrationService registrationService;

    @Test
    void registersOriginalInputAndReturnsCreated() throws Exception {
        mockMvc.perform(post("/api/v1/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Rohan123\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("Rohan123"))
                .andExpect(jsonPath("$.message").value("Username registered successfully"));

        verify(registrationService).register("Rohan123");
    }

    @Test
    void duplicateUsernameReturnsConflict() throws Exception {
        doThrow(new UsernameAlreadyRegisteredException())
                .when(registrationService).register("Rohan123");

        mockMvc.perform(post("/api/v1/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Rohan123\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Username is already taken"))
                .andExpect(jsonPath("$.error").doesNotExist());
    }

    @Test
    void invalidUsernameReturnsBadRequest() throws Exception {
        doThrow(new UsernameValidationException("invalid"))
                .when(registrationService).register("abc");

        mockMvc.perform(post("/api/v1/users/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_USERNAME"));
    }

    @Test
    void missingRequestBodyReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/users/register")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("INVALID_REQUEST"));
    }
}
