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

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.stereotype.Service

import de.dkfz.tbi.otp.config.ConfigService

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Authenticates REST API clients by one shared secret configured in {@code otp.api.secret}.
 *
 * Every client presenting the secret is the same technical identity {@link #API_CLIENT_NAME} with the single role
 * {@link #ROLE_API_CLIENT}; there are no per-user identities, so OTP user roles and project permissions do not apply.
 *
 * No database access happens here, so this service is intentionally not transactional.
 */
@Service
class ApiAuthenticationService {

    static final String API_CLIENT_NAME = "otp-api-client"

    static final String ROLE_API_CLIENT = "ROLE_API_CLIENT"

    static final int MIN_SECRET_LENGTH = 32

    private final ConfigService configService

    ApiAuthenticationService(ConfigService configService) {
        this.configService = configService
    }

    boolean isApiEnabled() {
        return configService.apiSecret.length() >= MIN_SECRET_LENGTH
    }

    /**
     * @return the authentication of the API client, if the presented secret matches the configured one
     * @throws InvalidApiSecretException if the secret does not match or the API is disabled
     */
    Authentication authenticate(String presentedSecret) throws InvalidApiSecretException {
        if (!apiEnabled) {
            throw new InvalidApiSecretException("The OTP REST API is disabled")
        }
        if (!presentedSecret || !secretMatches(presentedSecret, configService.apiSecret)) {
            throw new InvalidApiSecretException("Invalid API secret")
        }
        return UsernamePasswordAuthenticationToken.authenticated(API_CLIENT_NAME, null, [new SimpleGrantedAuthority(ROLE_API_CLIENT)])
    }

    /**
     * Compares in constant time; hashing first also hides the length of the configured secret.
     */
    private static boolean secretMatches(String presented, String configured) {
        return MessageDigest.isEqual(sha256(presented), sha256(configured))
    }

    private static byte[] sha256(String value) {
        return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))
    }
}
