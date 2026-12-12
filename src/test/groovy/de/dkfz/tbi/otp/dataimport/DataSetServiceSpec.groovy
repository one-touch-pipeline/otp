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
import grails.testing.services.ServiceUnitTest
import groovy.json.JsonOutput
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

class DataSetServiceSpec extends Specification implements DataTest, ServiceUnitTest<DataSetService>, DataImportDomainFactory {

    /**
     * schema with a required FILE key, an optional DIRECTORY key, which can also be null, and an optional MD5SUM key.
     * The keys are listed in an order different from the sorting by name.
     */
    private static final String FILE_AND_DIRECTORY_SCHEMA = '''{"type": "object", "properties": {
        "project": {"type": "string", "otpKeyType": "PROJECT"},
        "file": {"type": "string", "otpKeyType": "FILE"},
        "directory": {"type": ["string", "null"], "otpKeyType": "DIRECTORY"},
        "md5": {"type": "string", "otpKeyType": "MD5SUM"}}, "required": ["project", "file"]}'''

    @Override
    Class[] getDomainClassesToMock() {
        return [
                DataSet,
                DataType,
                DataTypeVersion,
                Key,
                ProcessingPriority,
                Project,
                Ticket,
        ]
    }

    void "getEntries, when the data set has a FILE and an MD5SUM value, then it returns the FILE entry with the md5sum"() {
        given:
        DataSet dataSet = createDataSet([:], false)

        expect:
        service.getEntries(dataSet) == [
                new DataSetEntryDto(keyName: 'file', keyType: KeyType.FILE, source: '/path/to/file.txt', md5sum: '0123456789abcdef0123456789abcdef'),
        ]
    }

    void "getEntries, when the data set has a FILE value without an MD5SUM value, then it returns the FILE entry without md5sum"() {
        given:
        DataSet dataSet = createDataSet([rawJsonData: '{"project": "project", "file": "/path/to/file.txt"}'], false)

        expect:
        service.getEntries(dataSet) == [
                new DataSetEntryDto(keyName: 'file', keyType: KeyType.FILE, source: '/path/to/file.txt', md5sum: null),
        ]
    }

    @Unroll
    void "getEntries, when the optional DIRECTORY value is #name, then the DIRECTORY key is skipped"() {
        given:
        DataSet dataSet = createDataSet([
                dataTypeVersion: createDataTypeVersion([rawJsonSchema: FILE_AND_DIRECTORY_SCHEMA], false),
                rawJsonData    : data,
        ], false)

        expect:
        service.getEntries(dataSet) == [
                new DataSetEntryDto(keyName: 'file', keyType: KeyType.FILE, source: '/path/to/file.txt', md5sum: null),
        ]

        where:
        name      | data
        'missing' | '{"project": "project", "file": "/path/to/file.txt"}'
        'null'    | '{"project": "project", "file": "/path/to/file.txt", "directory": null}'
    }

    void "getEntries, when the data set has a FILE, a DIRECTORY and an MD5SUM value, then it returns both entries sorted by name with the md5sum only on the FILE entry"() {
        given:
        DataSet dataSet = createDataSet([
                dataTypeVersion: createDataTypeVersion([rawJsonSchema: FILE_AND_DIRECTORY_SCHEMA], false),
                rawJsonData    : '''{"project": "project", "file": "/path/to/file.txt", "directory": "/path/to/directory",
                                    "md5": "0123456789abcdef0123456789abcdef"}''',
        ], false)

        expect:
        service.getEntries(dataSet) == [
                new DataSetEntryDto(keyName: 'directory', keyType: KeyType.DIRECTORY, source: '/path/to/directory', md5sum: null),
                new DataSetEntryDto(keyName: 'file', keyType: KeyType.FILE, source: '/path/to/file.txt', md5sum: '0123456789abcdef0123456789abcdef'),
        ]
    }

    @Unroll
    void "getEntries, when the schema has #name, then it returns one entry per key sorted by key name"() {
        given:
        String properties = pathKeys.collect { String key, KeyType type -> "\"${key}\": {\"type\": \"string\", \"otpKeyType\": \"${type}\"}" }.join(', ')
        DataSet dataSet = createDataSet([
                dataTypeVersion: createDataTypeVersion([rawJsonSchema: """{"type": "object", "properties": {
                        "project": {"type": "string", "otpKeyType": "PROJECT"}, ${properties}}, "required": ["project"]}"""], false),
                rawJsonData    : JsonOutput.toJson([project: 'project'] + pathKeys.collectEntries { String key, KeyType type -> [(key): "/path/to/${key}"] }),
        ], false)

        expect:
        service.getEntries(dataSet) == expectedOrder.collect { String key ->
            new DataSetEntryDto(keyName: key, keyType: pathKeys[key], source: "/path/to/${key}".toString(), md5sum: null)
        }

        where:
        name                             | pathKeys                                                                                     || expectedOrder
        'multiple files'                 | [fileC: KeyType.FILE, fileA: KeyType.FILE, fileB: KeyType.FILE]                              || ['fileA', 'fileB', 'fileC']
        'multiple directories'           | [dirB: KeyType.DIRECTORY, dirA: KeyType.DIRECTORY]                                           || ['dirA', 'dirB']
        'multiple files and directories' | [fileB: KeyType.FILE, dirB: KeyType.DIRECTORY, fileA: KeyType.FILE, dirA: KeyType.DIRECTORY] || ['dirA', 'dirB', 'fileA', 'fileB']
    }

    void "getEntries, when the data set has PROJECT and DATA keys, then they are never returned"() {
        given:
        DataSet dataSet = createDataSet([rawJsonData: '{"project": "project", "file": "/path/to/file.txt", "sampleId": "sample"}'], false)

        expect:
        service.getEntries(dataSet) == [
                new DataSetEntryDto(keyName: 'file', keyType: KeyType.FILE, source: '/path/to/file.txt', md5sum: null),
        ]
    }
}
