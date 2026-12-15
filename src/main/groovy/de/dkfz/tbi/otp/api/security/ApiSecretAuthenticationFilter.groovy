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
package de.dkfz.tbi.otp.api.security

import org.springframework.http.HttpHeaders
import org.springframework.security.core.AuthenticationException
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.web.filter.OncePerRequestFilter

import javax.servlet.FilterChain
import javax.servlet.ServletException
import javax.servlet.http.HttpServletRequest
import javax.servlet.http.HttpServletResponse

/**
 * Authenticates REST API requests carrying the shared secret as {@code Authorization: Bearer <secret>}.
 *
 * A wrong secret is rejected right away with 401. Requests without a bearer header pass through unauthenticated
 * and are then rejected by the authorization rules of the API filter chain.
 *
 * Only used in the REST API filter chain; deliberately not a Spring bean, since Spring Boot would otherwise register
 * it as a servlet filter for every request.
 */
class ApiSecretAuthenticationFilter extends OncePerRequestFilter {

    static final String BEARER_PREFIX = "Bearer "

    private final ApiAuthenticationService apiAuthenticationService

    private final AuthenticationEntryPoint authenticationEntryPoint

    ApiSecretAuthenticationFilter(ApiAuthenticationService apiAuthenticationService, AuthenticationEntryPoint authenticationEntryPoint) {
        this.apiAuthenticationService = apiAuthenticationService
        this.authenticationEntryPoint = authenticationEntryPoint
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION)
        if (!header || !header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            filterChain.doFilter(request, response)
            return
        }

        try {
            SecurityContext context = SecurityContextHolder.createEmptyContext()
            context.authentication = apiAuthenticationService.authenticate(header.substring(BEARER_PREFIX.length()).trim())
            SecurityContextHolder.context = context
        } catch (AuthenticationException e) {
            SecurityContextHolder.clearContext()
            logger.debug("Rejected REST API request: ${e.message}")
            authenticationEntryPoint.commence(request, response, e)
            return
        }

        filterChain.doFilter(request, response)
    }
}
