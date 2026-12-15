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
package de.dkfz.tbi.otp.api.dataimport

import org.springframework.http.*
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.bind.annotation.*

import de.dkfz.tbi.otp.api.error.ApiValidationException
import de.dkfz.tbi.otp.dataimport.DataImportRequestResult
import de.dkfz.tbi.otp.dataimport.DataImportRequestService

import javax.servlet.http.HttpServletRequest
import java.nio.charset.StandardCharsets

/**
 * REST resource {@code /api/v1/data-import/requests} to submit import requests for arbitrary data types.
 *
 * A plain Spring MVC controller: errors are thrown as exceptions and answered as JSON by
 * {@link de.dkfz.tbi.otp.api.error.ApiExceptionHandler}. The request body is not bound to a DTO, because its structure depends on the
 * data type and version it names: {@link DataImportRequestService} validates the raw JSON against the generic schema and the schema of
 * the data type. All validation errors are returned in one 400 response.
 */
@RestController
@RequestMapping("/api/v1/data-import/requests")
@PreAuthorize("hasRole('ROLE_API_CLIENT')")
class DataImportApiController {

    private final DataImportRequestService dataImportRequestService

    DataImportApiController(DataImportRequestService dataImportRequestService) {
        this.dataImportRequestService = dataImportRequestService
    }

    /**
     * Deliberately declares no {@code consumes} and no {@code Location} header: there is no resource to fetch an import request again,
     * the ticket number in the response is the reference.
     *
     * The checked {@link HttpMediaTypeNotSupportedException} has to be declared, otherwise the Spring AOP proxy of the method security
     * wraps it in an {@link java.lang.reflect.UndeclaredThrowableException} and the client would get a 500 instead of a 415.
     */
    @PostMapping
    ResponseEntity<DataImportResponseDto> create(
            @RequestBody byte[] body, HttpServletRequest request
    ) throws HttpMediaTypeNotSupportedException {
        requireJson(request)
        DataImportRequestResult result = dataImportRequestService.submitImportRequest(new String(body, StandardCharsets.UTF_8))
        if (!result.accepted) {
            List<Map<String, String>> errors = []
            result.errors.each { DataImportRequestResult.ErrorDetail error ->
                errors.add([field: error.location, code: error.code, message: error.message])
            }
            throw new ApiValidationException(errors)
        }
        DataImportRequestResult.Accepted accepted = result.acceptedRequest
        return ResponseEntity.status(HttpStatus.CREATED).body(new DataImportResponseDto(
                accepted.ticketNumber, accepted.registerDataSetId, accepted.dataType, accepted.version, accepted.projects,
        ))
    }

    private static void requireJson(HttpServletRequest request) throws HttpMediaTypeNotSupportedException {
        MediaType contentType = null
        try {
            contentType = request.contentType ? MediaType.parseMediaType(request.contentType) : null
        } catch (InvalidMediaTypeException ignored) {
            // treated like a missing content type
        }
        if (!contentType || !MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
            throw new HttpMediaTypeNotSupportedException(contentType, [MediaType.APPLICATION_JSON])
        }
    }
}
