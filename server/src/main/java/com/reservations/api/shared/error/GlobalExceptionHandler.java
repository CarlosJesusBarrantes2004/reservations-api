package com.reservations.api.shared.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import tools.jackson.core.JacksonException;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpServletRequest request) {
        List<FieldViolation> errors = exception.getBindingResult().getAllErrors().stream()
                .map(error -> new FieldViolation(
                        error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName(),
                        error.getDefaultMessage()))
                .toList();
        return error(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR,
                "Los datos de la solicitud no son válidos.", request, errors);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> handleHandlerMethodValidation(
            HandlerMethodValidationException exception,
            HttpServletRequest request) {
        List<FieldViolation> errors = new ArrayList<>();
        for (ParameterValidationResult result : exception.getParameterValidationResults()) {
            String parameterName = result.getMethodParameter().getParameterName();
            String field = parameterName == null ? "" : parameterName;
            for (MessageSourceResolvable validationError : result.getResolvableErrors()) {
                errors.add(new FieldViolation(field, validationError.getDefaultMessage()));
            }
        }
        return error(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR,
                "Los datos de la solicitud no son válidos.", request, errors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception,
            HttpServletRequest request) {
        return error(HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST,
                "El cuerpo de la solicitud no es válido.", request, jacksonPathErrors(exception));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleMethodArgumentTypeMismatch(
            MethodArgumentTypeMismatchException exception,
            HttpServletRequest request) {
        List<FieldViolation> errors = List.of(new FieldViolation(
                exception.getName(), "El valor del parámetro no es válido."));
        return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_PARAMETER,
                "El parámetro '" + exception.getName() + "' no es válido.", request, errors);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingServletRequestParameter(
            MissingServletRequestParameterException exception,
            HttpServletRequest request) {
        String parameterName = exception.getParameterName();
        List<FieldViolation> errors = List.of(new FieldViolation(
                parameterName, "El parámetro es obligatorio."));
        return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_PARAMETER,
                "El parámetro '" + parameterName + "' es obligatorio.", request, errors);
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(
            ApiException exception,
            HttpServletRequest request) {
        return error(exception.getStatus(), exception.getErrorCode(),
                exception.getMessage(), request, exception.getErrors(), exception.getSuggestedSlot());
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiError> handlePessimisticLockingFailure(
            PessimisticLockingFailureException exception,
            HttpServletRequest request) {
        return error(HttpStatus.CONFLICT, ErrorCode.RESOURCE_BUSY,
                "El recurso está siendo modificado por otra operación. Intente nuevamente.", request, List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpectedException(
            Exception exception,
            HttpServletRequest request) {
        log.error("Unhandled exception while processing {}", request.getRequestURI(), exception);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                "Ocurrió un error interno.", request, List.of());
    }

    private ResponseEntity<ApiError> error(
            HttpStatus status,
            ErrorCode code,
            String message,
            HttpServletRequest request,
            List<FieldViolation> errors) {
        return error(status, code, message, request, errors, null);
    }

    private ResponseEntity<ApiError> error(
            HttpStatus status,
            ErrorCode code,
            String message,
            HttpServletRequest request,
            List<FieldViolation> errors,
            SuggestedSlot suggestedSlot) {
        ApiError body = new ApiError(
                Instant.now(clock),
                status.value(),
                code,
                message,
                request.getRequestURI(),
                errors,
                suggestedSlot);
        return ResponseEntity.status(status).body(body);
    }

    private static List<FieldViolation> jacksonPathErrors(HttpMessageNotReadableException exception) {
        Throwable current = exception.getCause();
        while (current != null) {
            if (current instanceof JacksonException jacksonException) {
                List<JacksonException.Reference> path = jacksonException.getPath();
                if (!path.isEmpty()) {
                    String field = path.stream()
                            .map(GlobalExceptionHandler::referenceName)
                            .collect(Collectors.joining("."));
                    return List.of(new FieldViolation(field, "El valor no tiene un formato válido."));
                }
            }
            current = current.getCause();
        }
        return List.of();
    }

    private static String referenceName(JacksonException.Reference reference) {
        if (reference.getPropertyName() != null) {
            return reference.getPropertyName();
        }
        return "[" + reference.getIndex() + "]";
    }
}
