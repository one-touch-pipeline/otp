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

import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

import de.dkfz.tbi.otp.api.ApiPaths

import javax.servlet.http.HttpServletRequest

/**
 * Answers requests below {@code /api/} that no other REST API handler matches with a JSON 404 instead of the HTML error
 * pages of the GUI. This includes HTTP methods that a path does not support: they get 404 as well, not 405.
 *
 * Spring MVC prefers every more specific mapping over this catch-all mapping, so this handler only gets the leftovers.
 */
@RestController
@PreAuthorize("hasRole('ROLE_API_CLIENT')")
class ApiFallbackController {

    @RequestMapping(ApiPaths.ALL)
    ResponseEntity<Map<String, Object>> fallback(HttpServletRequest request) {
        String path = request.requestURI.substring(request.contextPath.length())
        return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(ApiErrorResponseHandler.errorBody(HttpStatus.NOT_FOUND, "No REST API endpoint for ${request.method} ${path}", request.requestURI))
    }
}
