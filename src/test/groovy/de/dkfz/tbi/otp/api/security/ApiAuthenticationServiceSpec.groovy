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

import org.springframework.security.core.Authentication
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.config.ConfigService
import de.dkfz.tbi.otp.config.OtpProperty

class ApiAuthenticationServiceSpec extends Specification {

    static final String SECRET = "0123456789abcdef0123456789abcdef-test-secret"

    ApiAuthenticationService service
    String secret = SECRET

    void setup() {
        service = new ApiAuthenticationService(Mock(ConfigService) {
            _ * getApiSecret() >> { secret }
        })
    }

    @Unroll
    void "isApiEnabled, when the secret has #configuredSecret.length() characters, returns #expected"() {
        given:
        secret = configuredSecret

        expect:
        service.apiEnabled == expected

        where:
        configuredSecret                                       || expected
        ""                                                     || false
        "x" * (ApiAuthenticationService.MIN_SECRET_LENGTH - 1) || false
        "x" * ApiAuthenticationService.MIN_SECRET_LENGTH       || true
    }

    void "the startup validation of otp.api.secret requires the same minimum length, so a too short secret stops OTP from starting"() {
        expect:
        OtpProperty.API_SECRET.validator.validate("")
        OtpProperty.API_SECRET.validator.validate("x" * ApiAuthenticationService.MIN_SECRET_LENGTH)
        !OtpProperty.API_SECRET.validator.validate("x" * (ApiAuthenticationService.MIN_SECRET_LENGTH - 1))
    }

    void "authenticate, when the secret matches, returns the API client with only the API client role"() {
        when:
        Authentication authentication = service.authenticate(SECRET)

        then:
        authentication.authenticated
        authentication.name == ApiAuthenticationService.API_CLIENT_NAME
        authentication.credentials == null
        authentication.authorities*.authority == [ApiAuthenticationService.ROLE_API_CLIENT]
    }

    @Unroll
    void "authenticate, when the presented secret is #reason, throws 'Invalid API secret'"() {
        when:
        service.authenticate(presented)

        then:
        InvalidApiSecretException e = thrown()
        e.message == "Invalid API secret"

        where:
        reason                       | presented
        "null"                       | null
        "empty"                      | ""
        "different"                  | "fedcba9876543210fedcba9876543210-other-secret"
        "a prefix of the secret"     | SECRET[0..-2]
        "the secret plus a char"     | SECRET + "x"
        "the secret in other case"   | SECRET.toUpperCase()
        "the secret with whitespace" | " ${SECRET}"
    }

    void "authenticate, when the API is disabled by a too short secret, throws an error even for the configured value"() {
        given:
        secret = "short-secret"

        when:
        service.authenticate("short-secret")

        then:
        InvalidApiSecretException e = thrown()
        e.message == "The OTP REST API is disabled"
    }
}
