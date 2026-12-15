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

import org.springframework.core.MethodParameter
import org.springframework.http.*
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.mock.http.MockHttpInputMessage
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.validation.BeanPropertyBindingResult
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.api.dataimport.DataImportApiController

import javax.servlet.http.HttpServletRequest

class ApiExceptionHandlerSpec extends Specification {

    ApiExceptionHandler handler = new ApiExceptionHandler()
    ServletWebRequest request = new ServletWebRequest(new MockHttpServletRequest("POST", "/api/v1/data-import/requests"))

    void "handleNotFound, answers 404 with the message of the exception"() {
        expect:
        assertError(handler.handleNotFound(new ApiNotFoundException("No import request with id '1'"), request), HttpStatus.NOT_FOUND, "No import request with id '1'")
    }

    void "handleAccessDenied, answers 403 like the API filter chain"() {
        expect:
        assertError(handler.handleAccessDenied(request), HttpStatus.FORBIDDEN,
                ApiErrorResponseHandler.ACCESS_DENIED_MESSAGE)
    }

    void "handleUnexpected, answers 500 without the details of the exception"() {
        expect:
        assertError(
            handler.handleUnexpected(new IllegalStateException("secret internal detail"), request),
            HttpStatus.INTERNAL_SERVER_ERROR,
            ApiExceptionHandler.INTERNAL_ERROR_MESSAGE
        )
    }

    void "handleException, when validation failed, answers 400 with the field and code of every field error"() {
        given:
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new ExampleRequest(), "exampleRequest")
        bindingResult.rejectValue("name", "NotBlank")
        bindingResult.rejectValue("description", "Size")
        MethodParameter parameter = new MethodParameter(DataImportApiController.getMethod("create", byte[], HttpServletRequest), 0)

        when:
        ResponseEntity<Object> response = handler.handleException(new MethodArgumentNotValidException(parameter, bindingResult), request)

        then:
        response.statusCode == HttpStatus.BAD_REQUEST
        response.headers.getFirst(HttpHeaders.CONTENT_TYPE) == MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.body == [
                type    : "about:blank",
                title   : "Bad Request",
                status  : 400,
                detail  : ApiExceptionHandler.VALIDATION_FAILED_MESSAGE,
                instance: "/api/v1/data-import/requests",
                errors  : [[field: "name", code: "NotBlank"], [field: "description", code: "Size"]],
        ]
    }

    @Unroll
    void "handleException, for #exception.class.simpleName, answers #status '#message'"() {
        when:
        ResponseEntity<Object> response = handler.handleException(exception, request)

        then:
        assertError(response, status, message)

        where:
        exception                                                                                      || status                            | message
        new HttpMessageNotReadableException("JSON parse error", new MockHttpInputMessage(new byte[0])) || HttpStatus.BAD_REQUEST            | ApiExceptionHandler.MALFORMED_BODY_MESSAGE
        new MethodArgumentTypeMismatchException("abc", Long, "id", null, null)                         || HttpStatus.BAD_REQUEST            | "Invalid value 'abc' for parameter 'id'"
        new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN, [MediaType.APPLICATION_JSON])     || HttpStatus.UNSUPPORTED_MEDIA_TYPE | "Content type 'text/plain' is not supported, send 'application/json'"
        new HttpRequestMethodNotSupportedException("PUT", ["GET"])                                     || HttpStatus.METHOD_NOT_ALLOWED     | "Method 'PUT' is not supported by this endpoint"
        new MissingServletRequestParameterException("name", "String")                                  || HttpStatus.BAD_REQUEST            | "Bad Request"
    }

    void "handleException, keeps the headers Spring adds, e.g. Accept on 415"() {
        when:
        ResponseEntity<Object> response = handler.handleException(
                new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN, [MediaType.APPLICATION_JSON]), request)

        then:
        response.headers.getFirst(HttpHeaders.ACCEPT) == MediaType.APPLICATION_JSON_VALUE
        response.headers.getFirst(HttpHeaders.CONTENT_TYPE) == MediaType.APPLICATION_PROBLEM_JSON_VALUE
    }

    private static boolean assertError(ResponseEntity<Object> response, HttpStatus status, String detail) {
        assert response.statusCode == status
        assert response.headers.getFirst(HttpHeaders.CONTENT_TYPE) == MediaType.APPLICATION_PROBLEM_JSON_VALUE
        assert response.body == [type: "about:blank", title: status.reasonPhrase, status: status.value(), detail: detail, instance: "/api/v1/data-import/requests"]
        return true
    }

    // minimal request body, only needed to build a MethodArgumentNotValidException
    static class ExampleRequest {
        String name
        String description
    }
}
