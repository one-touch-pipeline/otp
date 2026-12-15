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
package de.dkfz.tbi.otp.dataimport

import groovy.transform.Immutable

/**
 * Outcome of submitting an arbitrary data import request: either accepted (with the values of the created {@link RegisterDataSet})
 * or rejected (with all collected validation errors).
 *
 * The accepted request only holds plain values, since the {@link RegisterDataSet} must not leave the transaction of the service.
 */
class DataImportRequestResult {

    final boolean accepted
    final Accepted acceptedRequest
    final List<ErrorDetail> errors

    private DataImportRequestResult(boolean accepted, Accepted acceptedRequest, List<ErrorDetail> errors) {
        this.accepted = accepted
        this.acceptedRequest = acceptedRequest
        this.errors = errors.asImmutable()
    }

    static DataImportRequestResult accept(Accepted acceptedRequest) {
        return new DataImportRequestResult(true, acceptedRequest, [])
    }

    static DataImportRequestResult reject(List<ErrorDetail> errors) {
        return new DataImportRequestResult(false, null, errors)
    }

    @Immutable
    static class Accepted {
        String ticketNumber
        long registerDataSetId
        String dataType
        int version
        List<String> projects
    }

    @Immutable
    static class ErrorDetail {
        String code
        String location
        String message
    }
}
