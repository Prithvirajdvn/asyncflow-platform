package com.asyncflow.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.asyncflow.task.entity.Task;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Every exception type must become the standard ApiError JSON with the right status and no internal details. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/example");

    @Test
    void anApiExceptionKeepsItsStatusAndMessage() {
        ResponseEntity<ApiError> response = handler.handleApi(ApiException.notFound("Task not found"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(404);
        ApiError body = response.getBody();
        assertThat(body.status()).isEqualTo(404);
        assertThat(body.error()).isEqualTo("Not Found");
        assertThat(body.message()).isEqualTo("Task not found");
        assertThat(body.path()).isEqualTo("/api/v1/example");
        assertThat(body.timestamp()).isNotNull();
        assertThat(body.fieldErrors()).isNull();
    }

    @Test
    void validationFailuresListEveryInvalidField() throws Exception {
        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "request");
        binding.addError(new FieldError("request", "name", "must not be blank"));
        binding.addError(new FieldError("request", "email", "must be a valid email"));
        MethodArgumentNotValidException exception = new MethodArgumentNotValidException(parameter(), binding);

        ResponseEntity<ApiError> response = handler.handleValidation(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().message()).isEqualTo("Validation failed");
        assertThat(response.getBody().fieldErrors()).containsExactly(
                new ApiError.FieldViolation("name", "must not be blank"),
                new ApiError.FieldViolation("email", "must be a valid email"));
    }

    @Test
    void anUnreadableBodyGivesAGenericMessageWithoutParserDetails() {
        HttpMessageNotReadableException exception = new HttpMessageNotReadableException(
                "JSON parse error: Cannot deserialize value of type com.asyncflow.SecretInternalClass",
                new MockHttpInputMessage(new byte[0]));

        ResponseEntity<ApiError> response = handler.handleUnreadableBody(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().message()).doesNotContain("SecretInternalClass");
    }

    @Test
    void aBadParameterValueNamesTheParameter() throws Exception {
        MethodArgumentTypeMismatchException exception = new MethodArgumentTypeMismatchException(
                "abc", Long.class, "projectId", parameter(), new NumberFormatException());

        ResponseEntity<ApiError> response = handler.handleTypeMismatch(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().message()).isEqualTo("Invalid value 'abc' for parameter 'projectId'");
    }

    @Test
    void anOptimisticLockFailureIsAConflict() {
        ResponseEntity<ApiError> response =
                handler.handleOptimisticLock(new ObjectOptimisticLockingFailureException(Task.class, 5L), request);

        assertThat(response.getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void aDatabaseConstraintViolationIsAConflictThatDoesNotLeakSql() {
        DataIntegrityViolationException exception = new DataIntegrityViolationException(
                "duplicate key value violates unique constraint \"uq_users_username\"");

        ResponseEntity<ApiError> response = handler.handleDataIntegrity(exception, request);

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().message()).isEqualTo("The request conflicts with existing data");
        assertThat(response.getBody().message()).doesNotContain("uq_users_username");
    }

    @Test
    void securityExceptionsThrownInsideControllersAreNot500s() {
        ResponseEntity<ApiError> denied = handler.handleAccessDenied(new AccessDeniedException("internal detail"), request);
        ResponseEntity<ApiError> unauthenticated =
                handler.handleAuthentication(new BadCredentialsException("internal detail"), request);

        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(unauthenticated.getStatusCode().value()).isEqualTo(401);
        assertThat(denied.getBody().message()).doesNotContain("internal detail");
        assertThat(unauthenticated.getBody().message()).doesNotContain("internal detail");
    }

    @Test
    void springsOwnClientErrorsKeepTheirStatus() {
        ResponseEntity<ApiError> wrongMethod =
                handler.handleUnexpected(new HttpRequestMethodNotSupportedException("DELETE"), request);
        ResponseEntity<ApiError> noSuchPath =
                handler.handleUnexpected(new NoResourceFoundException(HttpMethod.GET, "api/v1/nothing"), request);

        assertThat(wrongMethod.getStatusCode().value()).isEqualTo(405);
        assertThat(noSuchPath.getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void anUnexpectedExceptionBecomesAGeneric500() {
        ResponseEntity<ApiError> response =
                handler.handleUnexpected(new IllegalStateException("the database password is hunter2"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("An unexpected error occurred");
        assertThat(response.getBody().message()).doesNotContain("hunter2");
    }

    // ---- helpers ----

    @SuppressWarnings("unused")
    void exampleTarget(String value) { }

    private MethodParameter parameter() throws NoSuchMethodException {
        Method method = GlobalExceptionHandlerTest.class.getDeclaredMethod("exampleTarget", String.class);
        return new MethodParameter(method, 0);
    }
}
