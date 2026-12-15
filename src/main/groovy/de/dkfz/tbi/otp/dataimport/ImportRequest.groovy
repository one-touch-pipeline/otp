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

import com.fasterxml.jackson.databind.JsonNode
import groovy.transform.TupleConstructor

/**
 * An import request whose envelope is valid ({@link DataImportSchemaValidator#parseRequestEnvelope}), parsed only once.
 *
 * Holding the parsed values instead of the JSON text means that the fields are read without parsing the request again, and that
 * code working with an {@link ImportRequest} does not have to check the envelope again. The rows are only known to be a non-empty array;
 * they are checked against the row schema of a {@link DataTypeVersion} ({@link DataImportSchemaValidator#validateImportRequest}).
 */
@TupleConstructor
class ImportRequest {

    /** the request as sent, which is stored as {@link RegisterDataSet#rawJsonData} */
    final String rawJson

    final JsonNode root

    final String dataType

    final int version

    final BigInteger ticketNumber

    final JsonNode rows

    int getRowCount() {
        return rows.size()
    }
}
