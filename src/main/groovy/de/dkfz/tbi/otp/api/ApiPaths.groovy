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
package de.dkfz.tbi.otp.api

/**
 * URL patterns of the REST API.
 */
final class ApiPaths {

    /**
     * Every path of the REST API.
     *
     * <p>Requests to these paths are handled by the stateless API filter chain ({@code SecurityConfiguration#apiSecurityFilterChain})
     * and the Spring MVC controllers in this package and its subpackages, never by the session-based GUI.</p>
     *
     * <p><b>Grails interceptors:</b> Grails runs its interceptors for every request, including those handled by Spring MVC
     * controllers. A GUI interceptor that needs a logged-in OTP user or redirects to a GUI page must therefore exclude the
     * REST API with {@code .except(uri: ApiPaths.ALL)}: the API client authenticated by the shared secret is no OTP user.
     * This applies to {@code PrivacyPolicyInterceptor}, {@code NoProjectInterceptor} and {@code ProjectSelectionInterceptor};
     * without these exclusions authenticated API requests fail with 500, which {@code ApiSecurityIntegrationSpec} detects.</p>
     */
    static final String ALL = "/api/**"

    private ApiPaths() {
    }
}
