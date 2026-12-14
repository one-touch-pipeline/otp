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

import groovy.json.JsonOutput
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.tracking.Ticket

class RegisterDataSetValidatorSpec extends Specification {

    private static final DataTypeVersion VERSION = new DataTypeVersion(
            dataType: new DataType(name: 'ONT'), dataTypeVersion: 3, rawJsonSchema: DataImportSchemaValidatorSpec.VALID_SCHEMA
     )

    /** data type versions without a request schema, for which only the envelope of the request is checked */
    private static final Map<String, DataTypeVersion> VERSIONS_WITHOUT_REQUEST_SCHEMA = [
            'null'               : null,
            'without data type'  : new DataTypeVersion(dataTypeVersion: 1, rawJsonSchema: DataImportSchemaValidatorSpec.VALID_SCHEMA),
            'without type name'  : new DataTypeVersion(dataType: new DataType(), dataTypeVersion: 1, rawJsonSchema: DataImportSchemaValidatorSpec.VALID_SCHEMA),
            'with invalid schema': new DataTypeVersion(dataType: new DataType(name: 'ONT'), dataTypeVersion: 1, rawJsonSchema: '{"type": "string"}'),
    ]

    private static String request(Map<String, Object> changes = [:]) {
        return JsonOutput.toJson([dataType: 'ONT', version: 3, ticketNumber: 12345, rows: [[project: 'p', file: '/a']]] + changes)
    }

    void "validateRawJsonData, when the ticket numbers differ, then the detail contains both numbers"() {
        expect:
        RegisterDataSetValidator.validateRawJsonData(request(ticketNumber: 12346), VERSION, new Ticket(ticketNumber: '0012345'))*.detail ==
                ["requested '12346', ticket '0012345'"]
    }

    @Unroll
    void "validateRawJsonData, when ticketNumber is #requested and ticket is '#stored', then return #expected"() {
        when:
        List<JsonValidationError> errors = RegisterDataSetValidator.validateRawJsonData(
                request(ticketNumber: requested), VERSION, new Ticket(ticketNumber: stored))

        then:
        errors*.code == expected
        errors*.location == (expected ? ['#/ticketNumber'] : [])

        where:
        requested               | stored                  || expected
        12345                   | '12345'                 || []
        12345                   | '0012345'               || []
        12345                   | '12346'                 || [RegisterDataSetValidator.TICKET_NUMBER_MISMATCH]
        123456789012345678901G  | '123456789012345678901' || []
        123456789012345678901G  | '123456789012345678900' || [RegisterDataSetValidator.TICKET_NUMBER_MISMATCH]
    }

    @Unroll
    void "validateRawJsonData, when ticket is #ticketCase, then return no ticket error"() {
        expect:
        RegisterDataSetValidator.validateRawJsonData(request(), VERSION, ticket) == []

        where:
        ticketCase                | ticket
        'null'                    | null
        'not a number'        | new Ticket()
        'an invalid number'   | new Ticket(ticketNumber: 'abc')
    }

    void "validateRawJsonData, when request does not match the schema, then return only the schema errors"() {
        when:
        List<JsonValidationError> errors = RegisterDataSetValidator.validateRawJsonData(
                request(version: 4), VERSION, new Ticket(ticketNumber: '99'))

        then:
        errors*.code == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location == ['#/version']
    }

    @Unroll
    void "validateRawJsonData, when data type version is #versionCase and the request matches the envelope, then return no errors"() {
        expect:
        RegisterDataSetValidator.validateRawJsonData(request(rows: [[any: 'row']]), version, new Ticket(ticketNumber: '12345')) == []

        where:
        versionCase << VERSIONS_WITHOUT_REQUEST_SCHEMA.keySet()
        version << VERSIONS_WITHOUT_REQUEST_SCHEMA.values()
    }

    @Unroll
    void "validateRawJsonData, when data type version is #versionCase and the request does not match the envelope, then return the envelope errors"() {
        when:
        List<JsonValidationError> errors = RegisterDataSetValidator.validateRawJsonData('{"any": "object"}', version, new Ticket(ticketNumber: '1'))

        then:
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location.unique() == [DataImportSchemaValidator.ROOT]
        ['dataType', 'version', 'ticketNumber', 'rows', 'any'].every { String field -> errors*.detail.any { it.contains(field) } }

        where:
        versionCase << VERSIONS_WITHOUT_REQUEST_SCHEMA.keySet()
        version << VERSIONS_WITHOUT_REQUEST_SCHEMA.values()
    }

    @Unroll
    void "validateRawJsonData, when data type version is #versionCase and the request is no object, then return no object"() {
        expect:
        RegisterDataSetValidator.validateRawJsonData('[1, 2]', version, null)*.code == [DataImportSchemaValidator.NO_OBJECT]

        where:
        versionCase << VERSIONS_WITHOUT_REQUEST_SCHEMA.keySet()
        version << VERSIONS_WITHOUT_REQUEST_SCHEMA.values()
    }

    @Unroll
    void "validateRawJsonData, when data type version is #versionCase and the ticket numbers differ, then return ticket number mismatch"() {
        expect:
        RegisterDataSetValidator.validateRawJsonData(request(), version, new Ticket(ticketNumber: '99'))*.code ==
                [RegisterDataSetValidator.TICKET_NUMBER_MISMATCH]

        where:
        versionCase << VERSIONS_WITHOUT_REQUEST_SCHEMA.keySet()
        version << VERSIONS_WITHOUT_REQUEST_SCHEMA.values()
    }
}
