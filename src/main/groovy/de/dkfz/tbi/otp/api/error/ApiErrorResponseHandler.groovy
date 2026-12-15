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

import groovy.json.JsonOutput
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler

import de.dkfz.tbi.otp.api.security.InvalidApiSecretException

import javax.servlet.http.HttpServletRequest
import javax.servlet.http.HttpServletResponse
import java.nio.charset.StandardCharsets

/**
 * Answers failed authentication (401) and authorization (403) on the REST API with a JSON body instead of the
 * redirects and HTML pages used by the browser GUI.
 */
class ApiErrorResponseHandler implements AuthenticationEntryPoint, AccessDeniedHandler {

    static final String MISSING_SECRET_MESSAGE = "Authentication required: send the header 'Authorization: Bearer <api secret>'"

    static final String ACCESS_DENIED_MESSAGE = "You do not have the rights to perform this request"

    @Override
    void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, 'Bearer realm="otp"')
        String message = authException instanceof InvalidApiSecretException ? authException.message : MISSING_SECRET_MESSAGE
        writeError(request, response, HttpStatus.UNAUTHORIZED, message)
    }

    @Override
    void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) throws IOException {
        writeError(request, response, HttpStatus.FORBIDDEN, ACCESS_DENIED_MESSAGE)
    }

    static void writeError(HttpServletRequest request, HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        response.status = status.value()
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.characterEncoding = StandardCharsets.UTF_8.name()
        response.writer.write(JsonOutput.toJson(errorBody(status, detail, request.requestURI)))
        response.writer.flush()
    }

    /**
     * Error body in the format of RFC 9457 "Problem Details for HTTP APIs".
     */
    static Map<String, Object> errorBody(HttpStatus status, String detail, String instance) {
        return [
                type    : "about:blank",
                title   : status.reasonPhrase,
                status  : status.value(),
                detail  : detail,
                instance: instance,
        ]
    }
}
