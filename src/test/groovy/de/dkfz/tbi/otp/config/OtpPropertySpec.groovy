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
package de.dkfz.tbi.otp.config

import spock.lang.Specification

class OtpPropertySpec extends Specification {

    void "database timeout #key has a valid default and rejects unsafe values"() {
        when:
        OtpProperty property = OtpProperty.getByKey(key)

        then:
        property != null
        property.defaultValue == expectedDefault
        property.validator.validate(expectedDefault)
        !property.validator.validate('5min; invalid')

        where:
        key                                        | expectedDefault
        'otp.database.lock.timeout'                | '5min'
        'otp.database.idle.in.transaction.timeout' | '60min'
    }

    void 'ensure that the keys are unique'() {
        expect:
        OtpProperty.values()*.key == OtpProperty.values()*.key.unique()
    }

    void "every property whose key names a password or secret is marked as secret, so its value is never shown"() {
        given:
        Set<OtpProperty> credentialProperties = OtpProperty.values().findAll { it.key ==~ /(?i).*(password|secret|pw)/ } as Set<OtpProperty>

        expect:
        credentialProperties
        OtpProperty.SECRETS.containsAll(credentialProperties)
        OtpProperty.API_SECRET.secret
        !OtpProperty.SSH_HOST.secret
    }

    void "default value of #otpProperty is valid for its validator"() {
        expect:
        otpProperty.validator.validate(otpProperty.defaultValue)

        where:
        otpProperty << OtpProperty.values().findAll {
            it.defaultValue
        }
    }
}
