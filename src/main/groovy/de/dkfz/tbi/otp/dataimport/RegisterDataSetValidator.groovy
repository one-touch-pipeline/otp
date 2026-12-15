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

import de.dkfz.tbi.otp.tracking.Ticket

/**
 * Rules for the import request stored in a {@link RegisterDataSet}, used by its constraints.
 */
class RegisterDataSetValidator {

    static final String TICKET_NUMBER_MISMATCH = "${DataImportSchemaValidator.CODE_PREFIX}ticket.number.mismatch"

    /**
     * Checks the import request against the request schema of the data type version ({@link DataImportSchemaValidator#validateRequest})
     * and, if it matches, that its ticket number is the number of the ticket. The numbers are compared as integers, so the stored
     * ticket number "0012345" matches the requested 12345.
     * If the data type version or the name of its data type is missing, or its row schema is missing or invalid, the request is only
     * checked against the envelope of the request schema ({@link DataImportSchemaValidator#parseRequestEnvelope}).
     * If the ticket or its number are missing or invalid, the ticket number is not compared; the ticket reports these errors itself.
     *
     * @return the validation errors, or an empty list if the request is valid
     */
    static List<JsonValidationError> validateRawJsonData(String rawJsonData, DataTypeVersion dataTypeVersion, Ticket ticket) {
        List<JsonValidationError> errors = hasRequestSchema(dataTypeVersion) ?
                DataImportSchemaValidator.validateRequest(rawJsonData, dataTypeVersion) :
                DataImportSchemaValidator.parseRequestEnvelope(rawJsonData).error ?: []
        return errors ?: validateTicketNumber(rawJsonData, ticket)
    }

    private static boolean hasRequestSchema(DataTypeVersion dataTypeVersion) {
        return dataTypeVersion?.dataType?.name && DataImportSchemaValidator.isValidRowSchema(dataTypeVersion.rawJsonSchema)
    }

    private static List<JsonValidationError> validateTicketNumber(String rawJsonData, Ticket ticket) {
        if (!hasValidNumber(ticket)) {
            return []
        }
        BigInteger requested = DataImportSchemaValidator.extractTicketNumber(rawJsonData)
        return requested == new BigInteger(ticket.ticketNumber) ? [] : [ticketNumberMismatch(requested, ticket)]
    }

    private static boolean hasValidNumber(Ticket ticket) {
        // the constraint returns the error message, or null for a valid number
        return ticket && Ticket.ticketNumberConstraint(ticket.ticketNumber) == null
    }

    /**
     * @return the error with both numbers as detail, e.g. "requested '12346', ticket '0012345'"
     */
    private static JsonValidationError ticketNumberMismatch(BigInteger requested, Ticket ticket) {
        String location = DataImportSchemaValidator.location(DataImportSchemaValidator.TICKET_NUMBER)
        return new JsonValidationError(TICKET_NUMBER_MISMATCH, location, "requested '${requested}', ticket '${ticket.ticketNumber}'".toString())
    }
}
