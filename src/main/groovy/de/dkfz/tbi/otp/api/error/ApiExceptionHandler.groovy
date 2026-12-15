/*
 * Copyright 2011-2026 The OTP authors
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package de.dkfz.tbi.otp.api.error

import groovy.util.logging.Slf4j
import org.springframework.beans.TypeMismatchException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.*
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.validation.FieldError
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

import de.dkfz.tbi.otp.api.ApiPaths

/**
 * Answers every exception thrown by the REST API controllers with a JSON error body in the format of
 * {@link ApiErrorResponseHandler#errorBody}, instead of the HTML error pages of the GUI.
 *
 * The standard Spring MVC exceptions (malformed body, failed validation, wrong parameter type, unsupported content type, ...)
 * keep the status Spring assigns to them in {@link ResponseEntityExceptionHandler}; only the body is replaced.
 *
 * Only applies to the controllers in the package of the REST API and its subpackages, so the GUI is not affected.
 */
@Slf4j
@RestControllerAdvice(basePackageClasses = ApiPaths)
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    static final String MALFORMED_BODY_MESSAGE = "Malformed JSON request body"

    static final String VALIDATION_FAILED_MESSAGE = "Validation failed"

    static final String INTERNAL_ERROR_MESSAGE = "An unexpected error occurred"

    static final String CONFLICT_MESSAGE = "The request conflicts with existing data"

    @ExceptionHandler(ApiNotFoundException)
    ResponseEntity<Object> handleNotFound(ApiNotFoundException e, WebRequest request) {
        return error(HttpStatus.NOT_FOUND, e.message, request)
    }

    @ExceptionHandler(ApiValidationException)
    ResponseEntity<Object> handleValidation(ApiValidationException e, WebRequest request) {
        Map<String, Object> body = ApiErrorResponseHandler.errorBody(HttpStatus.BAD_REQUEST, VALIDATION_FAILED_MESSAGE, path(request))
        body.errors = e.errors
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_PROBLEM_JSON).body((Object) body)
    }

    @ExceptionHandler(ApiConflictException)
    ResponseEntity<Object> handleConflict(ApiConflictException e, WebRequest request) {
        return error(HttpStatus.CONFLICT, e.message, request)
    }

    /**
     * A database constraint was violated although the domain validation passed, e.g. two requests created an item with
     * the same unique name at the same time. The database message is not returned, it contains table and constraint names.
     */
    @ExceptionHandler(DataIntegrityViolationException)
    ResponseEntity<Object> handleDataIntegrityViolation(DataIntegrityViolationException e, WebRequest request) {
        log.warn("Data integrity violation in REST API request ${describe(request)}: ${e.mostSpecificCause.message}")
        return error(HttpStatus.CONFLICT, CONFLICT_MESSAGE, request)
    }

    /**
     * Thrown by method security ({@code @PreAuthorize}); without this handler it would end up in {@link #handleUnexpected}.
     */
    @ExceptionHandler(AccessDeniedException)
    ResponseEntity<Object> handleAccessDenied(WebRequest request) {
        return error(HttpStatus.FORBIDDEN, ApiErrorResponseHandler.ACCESS_DENIED_MESSAGE, request)
    }

    @ExceptionHandler(Exception)
    ResponseEntity<Object> handleUnexpected(Exception e, WebRequest request) {
        log.error("Unexpected error in REST API request ${describe(request)}", e)
        return error(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_MESSAGE, request)
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
        MethodArgumentNotValidException e, HttpHeaders headers, HttpStatus status, WebRequest request
    ) {
        Map<String, Object> body = ApiErrorResponseHandler.errorBody(status, VALIDATION_FAILED_MESSAGE, path(request))
        body.errors = e.bindingResult.fieldErrors.collect { FieldError fieldError ->
            [field: fieldError.field, code: fieldError.code]
        }
        return handleExceptionInternal(e, body, headers, status, request)
    }

    /**
     * Gives every other standard Spring MVC exception a JSON error body; the original message of these exceptions is not
     * returned, since it may contain internal details such as class names.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers, HttpStatus status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("Error in REST API request ${describe(request)}", e)
        }
        HttpHeaders responseHeaders = new HttpHeaders()
        responseHeaders.putAll(headers)
        responseHeaders.contentType = MediaType.APPLICATION_PROBLEM_JSON
        return new ResponseEntity<Object>(body ?: ApiErrorResponseHandler.errorBody(status, detailFor(e, status), path(request)), responseHeaders, status)
    }

    private static String detailFor(Exception e, HttpStatus status) {
        switch (e) {
            case HttpMessageNotReadableException:
                return MALFORMED_BODY_MESSAGE
            case MethodArgumentTypeMismatchException:
                MethodArgumentTypeMismatchException mismatch = (MethodArgumentTypeMismatchException) e
                return "Invalid value '${mismatch.value}' for parameter '${mismatch.name}'"
            case TypeMismatchException:
                return "Invalid value '${((TypeMismatchException) e).value}'"
            case HttpMediaTypeNotSupportedException:
                return "Content type '${((HttpMediaTypeNotSupportedException) e).contentType}' is not supported, send '${MediaType.APPLICATION_JSON_VALUE}'"
            case HttpRequestMethodNotSupportedException:
                return "Method '${((HttpRequestMethodNotSupportedException) e).method}' is not supported by this endpoint"
            default:
                return status.reasonPhrase
        }
    }

    private static ResponseEntity<Object> error(HttpStatus status, String detail, WebRequest request) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body((Object) ApiErrorResponseHandler.errorBody(status, detail, path(request)))
    }

    private static String path(WebRequest request) {
        return ((ServletWebRequest) request).request.requestURI
    }

    private static String describe(WebRequest request) {
        return "${((ServletWebRequest) request).request.method} ${path(request)}"
    }
}
