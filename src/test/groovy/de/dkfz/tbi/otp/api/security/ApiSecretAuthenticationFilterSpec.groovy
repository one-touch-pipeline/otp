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

import groovy.json.JsonSlurper
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.api.error.ApiErrorResponseHandler

import javax.servlet.FilterChain
import javax.servlet.http.HttpServletResponse

class ApiSecretAuthenticationFilterSpec extends Specification {

    ApiAuthenticationService apiAuthenticationService = Mock(ApiAuthenticationService)
    FilterChain filterChain = Mock(FilterChain)
    ApiSecretAuthenticationFilter filter = new ApiSecretAuthenticationFilter(apiAuthenticationService, new ApiErrorResponseHandler())

    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/data-import/requests")
    MockHttpServletResponse response = new MockHttpServletResponse()

    void cleanup() {
        SecurityContextHolder.clearContext()
    }

    void "doFilter, when there is no Authorization header, continues unauthenticated"() {
        when:
        filter.doFilter(request, response, filterChain)

        then:
        1 * filterChain.doFilter(request, response) >> {
            assert SecurityContextHolder.context.authentication == null
        }
        0 * apiAuthenticationService._
    }

    void "doFilter, when the Authorization header is not a bearer header, continues unauthenticated"() {
        given:
        request.addHeader("Authorization", "Basic b3RwOm90cA==")

        when:
        filter.doFilter(request, response, filterChain)

        then:
        1 * filterChain.doFilter(request, response) >> {
            assert SecurityContextHolder.context.authentication == null
        }
        0 * apiAuthenticationService._
    }

    @Unroll
    void "doFilter, when the bearer secret is valid (prefix '#prefix'), authenticates the request as the API client"() {
        given:
        request.addHeader("Authorization", "${prefix}the-secret ")
        Authentication apiClient = UsernamePasswordAuthenticationToken.authenticated(
                ApiAuthenticationService.API_CLIENT_NAME, null, [new SimpleGrantedAuthority(ApiAuthenticationService.ROLE_API_CLIENT)])
        Authentication authenticationInChain = null

        when:
        filter.doFilter(request, response, filterChain)

        then:
        1 * apiAuthenticationService.authenticate("the-secret") >> apiClient
        1 * filterChain.doFilter(request, response) >> {
            authenticationInChain = SecurityContextHolder.context.authentication
        }
        authenticationInChain.is(apiClient)
        response.status == HttpServletResponse.SC_OK

        where:
        prefix << ["Bearer ", "bearer ", "BEARER "]
    }

    void "doFilter, when the secret is rejected, answers 401 with the rejection message as JSON and does not continue"() {
        given:
        request.addHeader("Authorization", "Bearer wrong-secret")

        when:
        filter.doFilter(request, response, filterChain)

        then:
        1 * apiAuthenticationService.authenticate("wrong-secret") >> { throw new InvalidApiSecretException("Invalid API secret") }
        0 * filterChain._
        SecurityContextHolder.context.authentication == null
        response.status == HttpServletResponse.SC_UNAUTHORIZED
        response.contentType.startsWith("application/problem+json")
        response.getHeader("WWW-Authenticate") == 'Bearer realm="otp"'
        new JsonSlurper().parseText(response.contentAsString).detail == "Invalid API secret"
    }
}
