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

import groovy.json.JsonSlurper
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.InsufficientAuthenticationException
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.api.security.InvalidApiSecretException

class ApiErrorResponseHandlerSpec extends Specification {

    ApiErrorResponseHandler handler = new ApiErrorResponseHandler()
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/data-import/requests")
    MockHttpServletResponse response = new MockHttpServletResponse()

    @Unroll
    void "commence, when authentication failed with #exception.class.simpleName, answers 401 '#message' as problem details"() {
        when:
        handler.commence(request, response, exception)

        then:
        response.status == 401
        response.contentType == "application/problem+json;charset=UTF-8"
        response.getHeader("WWW-Authenticate") == 'Bearer realm="otp"'
        new JsonSlurper().parseText(response.contentAsString) == [
                type    : "about:blank",
                title   : "Unauthorized",
                status  : 401,
                detail  : message,
                instance: "/api/v1/data-import/requests",
        ]

        where:
        exception                                                     || message
        new InsufficientAuthenticationException("Full auth required") || ApiErrorResponseHandler.MISSING_SECRET_MESSAGE
        new InvalidApiSecretException("Invalid API secret")           || "Invalid API secret"
    }

    void "handle, when access is denied, answers 403 as problem details"() {
        when:
        handler.handle(request, response, new AccessDeniedException("Access is denied"))

        then:
        response.status == 403
        response.contentType == "application/problem+json;charset=UTF-8"
        new JsonSlurper().parseText(response.contentAsString) == [
                type    : "about:blank",
                title   : "Forbidden",
                status  : 403,
                detail  : "You do not have the rights to perform this request",
                instance: "/api/v1/data-import/requests",
        ]
    }
}
