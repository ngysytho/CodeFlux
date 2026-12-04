package com.codemesh.common.error;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> api(ApiException ex) { return ResponseEntity.status(ex.status).body(new ApiError(ex.code, ex.getMessage())); }
    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class,
        HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        org.springframework.web.method.annotation.HandlerMethodValidationException.class})
    ResponseEntity<ApiError> validation(Exception ex) {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_INPUT", "Invalid request fields or parameters"));
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> constraint(DataIntegrityViolationException ex) {
        return ResponseEntity.status(409).body(new ApiError("CONSTRAINT_CONFLICT", "Duplicate value or invalid resource reference"));
    }
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ApiError> lock(PessimisticLockingFailureException ex) {
        return ResponseEntity.status(409).body(new ApiError("CONCURRENT_MODIFICATION", "Concurrent change; retry the request"));
    }
    @ExceptionHandler({org.springframework.dao.DataAccessResourceFailureException.class,
        org.springframework.transaction.CannotCreateTransactionException.class,
        org.springframework.dao.QueryTimeoutException.class})
    ResponseEntity<ApiError> unavailable(Exception ex) {
        return ResponseEntity.status(503).body(new ApiError("DEPENDENCY_UNAVAILABLE", "Database temporarily unavailable; retry later"));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception ex) {
        if (ex instanceof org.springframework.web.ErrorResponse error) {
            int status=error.getStatusCode().value();
            return ResponseEntity.status(status).body(new ApiError("HTTP_"+status, "Request could not be processed"));
        }
        return ResponseEntity.internalServerError().body(new ApiError("INTERNAL_ERROR", "Request could not be processed"));
    }
}
