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

import grails.testing.gorm.DataTest
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.springframework.validation.FieldError
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.TestCase
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

class RegisterDataSetSpec extends Specification implements DataTest, DataImportDomainFactory {

    @Override
    Class[] getDomainClassesToMock() {
        return [
                DataType,
                DataTypeVersion,
                Key,
                ProcessingPriority,
                Project,
                RegisterDataSet,
                Ticket,
        ]
    }

    void "validate, when all values are given, then it is valid"() {
        expect:
        createRegisterDataSet([:], false).validate()
    }

    void "create, when state is not given, then it is WAITING"() {
        expect:
        createRegisterDataSet().state == WorkflowCreateState.WAITING
    }

    @Unroll
    void "validate, when #property is null, then it is invalid"() {
        expect:
        TestCase.assertAtLeastExpectedValidateError(createRegisterDataSet([(property): null], false), property, 'nullable', null)

        where:
        property << ['ticket', 'dataTypeVersion', 'priority', 'projects', 'rawJsonData', 'state']
    }

    void "validate, when projects is empty, then it is invalid"() {
        expect:
        TestCase.assertValidateError(createRegisterDataSet([projects: [] as Set<Project>], false), 'projects', 'minSize.notmet', [] as Set<Project>)
    }

    void "validate, when there are several projects, then it is valid"() {
        expect:
        createRegisterDataSet([projects: [createProject(), createProject()] as Set<Project>], false).validate()
    }

    @Unroll
    void "validate, when rawJsonData is '#data', then it is invalid"() {
        expect:
        TestCase.assertValidateError(createRegisterDataSet([rawJsonData: data], false), 'rawJsonData', DataImportSchemaValidator.INVALID_JSON, null)

        where:
        data << ['{"rows": [', 'no json', '{"a": 1,}']
    }

    @Unroll
    void "validate, when rawJsonData is '#data', then it is invalid with #code"() {
        expect:
        TestCase.assertAtLeastExpectedValidateError(createRegisterDataSet([rawJsonData: data], false), 'rawJsonData', code, null)

        where:
        data                            || code
        '{}'                            || DataImportSchemaValidator.NOT_MATCHING_SCHEMA
        '[1, 2]'                        || DataImportSchemaValidator.NO_OBJECT
        '"text"'                        || DataImportSchemaValidator.NO_OBJECT
        '5'                             || DataImportSchemaValidator.NO_OBJECT
        '{"unknown": {"nested": true}}' || DataImportSchemaValidator.NOT_MATCHING_SCHEMA
    }

    void "validate, when the request has errors in several rows, then there is one error for each with the row in the location"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet([:], false)
        registerDataSet.rawJsonData = requestWithOverrides(registerDataSet, [rows: [[project: 'p'], [project: 'p', file: 5]]])

        when:
        registerDataSet.validate()

        then:
        List<FieldError> errors = registerDataSet.errors.getFieldErrors('rawJsonData')
        errors*.code == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA] * 2
        errors*.arguments*.getAt(0) == ['#/rows/0', '#/rows/1/file']
        errors*.codes*.getAt(0).unique() == ["registerDataSet.rawJsonData.${DataImportSchemaValidator.NOT_MATCHING_SCHEMA}".toString()]
    }

    void "validate, when many rows are invalid, then the errors do not contain the request"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet([:], false)
        registerDataSet.rawJsonData = requestWithOverrides(registerDataSet, [rows: (1..100).collect { [project: "marker-${it}", file: 'relative'] }])

        when:
        registerDataSet.validate()

        then:
        registerDataSet.errors.errorCount == 100
        registerDataSet.errors.allErrors.every { !it.toString().contains('marker-') }
    }

    void "validate, when a row has a relative path, then it is invalid with no absolute path at the row"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet([:], false)
        registerDataSet.rawJsonData = requestWithOverrides(registerDataSet, [rows: [[project: 'p', file: '/ok'], [project: 'p', file: 'relative']]])

        expect:
        TestCase.assertValidateError(registerDataSet, 'rawJsonData', DataImportSchemaValidator.NO_ABSOLUTE_PATH, null)
        registerDataSet.errors.getFieldError('rawJsonData').arguments[0] == '#/rows/1/file'
    }

    @Unroll
    void "validate, when the request does not match the #field of the register data set, then it is invalid with #code"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet([:], false)
        registerDataSet.rawJsonData = requestWithOverrides(registerDataSet, [(field): value])

        expect:
        TestCase.assertValidateError(registerDataSet, 'rawJsonData', code, null)
        registerDataSet.errors.getFieldError('rawJsonData').arguments[0] == "#/${field}".toString()

        where:
        field          | value   || code
        'dataType'     | 'other' || DataImportSchemaValidator.NOT_MATCHING_SCHEMA
        'version'      | 0       || DataImportSchemaValidator.NOT_MATCHING_SCHEMA
        'ticketNumber' | 1       || RegisterDataSetValidator.TICKET_NUMBER_MISMATCH
    }

    void "validate, when the stored ticket number has leading zeros, then it matches the requested number"() {
        given:
        RegisterDataSet registerDataSet = createRegisterDataSet([ticket: createTicket(ticketNumber: '0012345')], false)
        registerDataSet.rawJsonData = requestWithOverrides(registerDataSet, [ticketNumber: 12345])

        expect:
        registerDataSet.validate()
    }

    private static String requestWithOverrides(RegisterDataSet registerDataSet, Map<String, Object> changes) {
        Map<String, Object> request = new JsonSlurper().parseText(registerDataSet.rawJsonData) as Map<String, Object>
        return JsonOutput.toJson(request + changes)
    }
}
