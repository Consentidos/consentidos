package com.veterinaria.consentidos.core.middleware;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.veterinaria.consentidos.features.auth.domain.exception.LoginTemporarilyBlockedException;
import com.veterinaria.consentidos.features.person.domain.exception.PersonAlreadyExistsException;
import com.veterinaria.consentidos.features.person.domain.exception.PersonNotFoundException;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("ErrorHandler Tests")
class ErrorHandlerTest {
    
    private ErrorHandler errorHandler;
    private AutoCloseable mocks;
    
    @Mock
    private MethodArgumentNotValidException validationException;
    
    @Mock
    private BindingResult bindingResult;
    
    @Mock
    private WebRequest webRequest;
    
    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        errorHandler = new ErrorHandler();
    }

    @AfterEach
    void tearDown() throws Exception {
        mocks.close();
    }
    
    @Test
    @DisplayName("Should handle validation exceptions correctly")
    void testHandleValidationExceptions() {
        // Arrange
        FieldError fieldError1 = new FieldError("object", "field1", "error message 1");
        FieldError fieldError2 = new FieldError("object", "field2", "error message 2");
        List<FieldError> fieldErrors = List.of(fieldError1, fieldError2);
        
        when(validationException.getBindingResult()).thenReturn(bindingResult);
        when(bindingResult.getFieldErrors()).thenReturn(fieldErrors);
        when(webRequest.getDescription(false)).thenReturn("uri=/test/path");
        
        // Act
        ResponseEntity<Map<String, Object>> response = errorHandler.handleValidationExceptions(validationException, webRequest);
        
        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.get("status"));
        assertEquals("Validation Failed", body.get("error"));
        assertEquals("Invalid input parameters", body.get("message"));
        assertEquals("/test/path", body.get("path"));
        assertNotNull(body.get("timestamp"));
        
        @SuppressWarnings("unchecked")
        Map<String, String> errors = (Map<String, String>) body.get("errors");
        assertEquals("error message 1", errors.get("field1"));
        assertEquals("error message 2", errors.get("field2"));
    }
    
    @Test
    @DisplayName("Should handle illegal argument exceptions correctly")
    void testHandleIllegalArgumentException() {
        // Arrange
        IllegalArgumentException exception = new IllegalArgumentException("Invalid argument provided");
        when(webRequest.getDescription(false)).thenReturn("uri=/test/path");
        
        // Act
        ResponseEntity<Map<String, Object>> response = errorHandler.handleIllegalArgumentException(exception, webRequest);
        
        // Assert
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.get("status"));
        assertEquals("Invalid Argument", body.get("error"));
        assertEquals("Invalid argument provided", body.get("message"));
        assertEquals("/test/path", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }
    
    @Test
    @DisplayName("Should handle runtime exceptions correctly")
    void testHandleRuntimeException() {
        // Arrange
        RuntimeException exception = new RuntimeException("Something went wrong");
        when(webRequest.getDescription(false)).thenReturn("uri=/test/path");
        
        // Act
        ResponseEntity<Map<String, Object>> response = errorHandler.handleGenericException(exception, webRequest);
        
        // Assert
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(500, body.get("status"));
        assertEquals("Internal Server Error", body.get("error"));
        assertEquals("An unexpected error occurred", body.get("message"));
        assertEquals("/test/path", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }

    @Test
    @DisplayName("Should handle security exceptions correctly")
    void testHandleSecurityException() {
        // Arrange
        SecurityException exception = new SecurityException("Invalid credentials");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/login");

        // Act
        ResponseEntity<Map<String, Object>> response = errorHandler.handleSecurityException(exception, webRequest);

        // Assert
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(401, body.get("status"));
        assertEquals("Unauthorized", body.get("error"));
        assertEquals("Authentication required", body.get("message"));
        assertEquals("/api/auth/login", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }
    
    @Test
    @DisplayName("Should handle generic exceptions correctly")
    void testHandleGenericException() {
        // Arrange
        Exception exception = new Exception("Generic error");
        when(webRequest.getDescription(false)).thenReturn("uri=/test/path");
        
        // Act
        ResponseEntity<Map<String, Object>> response = errorHandler.handleGenericException(exception, webRequest);
        
        // Assert
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(500, body.get("status"));
        assertEquals("Internal Server Error", body.get("error"));
        assertEquals("An unexpected error occurred", body.get("message"));
        assertEquals("/test/path", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }

    @Test
    @DisplayName("Should keep the status of framework exceptions that declare one")
    void testHandleFrameworkExceptionWithStatus() {
        NoResourceFoundException exception = new NoResourceFoundException(HttpMethod.GET, "api/no-existe");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/no-existe");

        ResponseEntity<Map<String, Object>> response = errorHandler.handleGenericException(exception, webRequest);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(404, body.get("status"));
        assertEquals("Not Found", body.get("error"));
        assertEquals("Not Found", body.get("message"));
        assertEquals("/api/no-existe", body.get("path"));
    }

    @Test
    @DisplayName("Should answer too many requests with Retry-After when the login is blocked")
    void testHandleLoginTemporarilyBlocked() {
        LoginTemporarilyBlockedException exception = new LoginTemporarilyBlockedException(Duration.ofMillis(897_200));
        when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/login");

        ResponseEntity<Map<String, Object>> response = errorHandler.handleLoginTemporarilyBlocked(exception, webRequest);

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
        assertEquals("898", response.getHeaders().getFirst("Retry-After"));
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(429, body.get("status"));
        assertEquals("Too Many Requests", body.get("error"));
        assertEquals("Login temporarily blocked", body.get("message"));
        assertEquals("/api/auth/login", body.get("path"));
    }

    @Test
    @DisplayName("Should answer bad request when the body is missing or unreadable")
    void testHandleUnreadableBody() {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(
            "Required request body is missing", new MockHttpInputMessage(new byte[0]));
        when(webRequest.getDescription(false)).thenReturn("uri=/api/auth/login");

        ResponseEntity<Map<String, Object>> response = errorHandler.handleUnreadableBody(exception, webRequest);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(400, body.get("status"));
        assertEquals("Malformed Request", body.get("error"));
        assertEquals("Request body is missing or unreadable", body.get("message"));
        assertEquals("/api/auth/login", body.get("path"));
    }

    @Test
    @DisplayName("Should handle person not found")
    void testHandlePersonNotFound() {
        PersonNotFoundException exception = new PersonNotFoundException(42L);
        when(webRequest.getDescription(false)).thenReturn("uri=/api/persons/42");

        ResponseEntity<Map<String, Object>> response = errorHandler.handlePersonNotFoundException(exception, webRequest);

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(404, body.get("status"));
        assertEquals("Not Found", body.get("error"));
        assertEquals(exception.getMessage(), body.get("message"));
        assertEquals("/api/persons/42", body.get("path"));
    }

    @Test
    @DisplayName("Should handle person already exists")
    void testHandlePersonAlreadyExists() {
        PersonAlreadyExistsException exception = new PersonAlreadyExistsException("123");
        when(webRequest.getDescription(false)).thenReturn("uri=/api/persons");

        ResponseEntity<Map<String, Object>> response =
            errorHandler.handlePersonAlreadyExistsException(exception, webRequest);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(409, body.get("status"));
        assertEquals("Conflict", body.get("error"));
        assertEquals(exception.getMessage(), body.get("message"));
        assertEquals("/api/persons", body.get("path"));
    }

    @Test
    @DisplayName("Should sanitize request path against XSS payloads")
    void testSafePathAgainstScriptAndQueryPayloads() {
        when(webRequest.getDescription(false))
            .thenReturn("uri=/api/auth/login<script>alert(1)</script>?x=<img>");

        assertEquals("/api/auth/login", ErrorHandler.safePath(webRequest));
    }

    @Test
    @DisplayName("Should return empty path when description is missing")
    void testSafePathWhenDescriptionMissing() {
        when(webRequest.getDescription(false)).thenReturn(null);
        assertEquals("", ErrorHandler.safePath(webRequest));
    }

    @Test
    @DisplayName("Should return empty path when description is blank")
    void testSafePathWhenDescriptionBlank() {
        when(webRequest.getDescription(false)).thenReturn("   ");
        assertEquals("", ErrorHandler.safePath(webRequest));
    }

    @Test
    @DisplayName("Should accept description without uri prefix")
    void testSafePathWithoutUriPrefix() {
        when(webRequest.getDescription(false)).thenReturn("/api/auth/refresh");
        assertEquals("/api/auth/refresh", ErrorHandler.safePath(webRequest));
    }

    @Test
    @DisplayName("Should truncate path at max safe length")
    void testSafePathTruncatesAtMaxLength() {
        when(webRequest.getDescription(false)).thenReturn("uri=/" + "a".repeat(300));

        String path = ErrorHandler.safePath(webRequest);

        assertEquals(256, path.length());
        assertEquals("/" + "a".repeat(255), path);
    }
}