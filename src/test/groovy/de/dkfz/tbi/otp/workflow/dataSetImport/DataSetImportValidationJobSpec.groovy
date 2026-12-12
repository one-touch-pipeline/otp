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
package de.dkfz.tbi.otp.workflow.dataSetImport

import grails.testing.gorm.DataTest
import spock.lang.Specification
import spock.lang.TempDir
import spock.lang.Unroll

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.dataimport.DataSetEntryDto
import de.dkfz.tbi.otp.dataimport.DataSetService
import de.dkfz.tbi.otp.dataimport.DataSetWorkFileService
import de.dkfz.tbi.otp.dataimport.DataType
import de.dkfz.tbi.otp.dataimport.DataTypeVersion
import de.dkfz.tbi.otp.dataimport.Key
import de.dkfz.tbi.otp.dataimport.KeyType
import de.dkfz.tbi.otp.domainFactory.workflowSystem.DataSetImportWorkflowDomainFactory
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.workflow.ConcreteArtefactService
import de.dkfz.tbi.otp.workflow.shared.ValidationJobFailedException
import de.dkfz.tbi.otp.workflowExecution.LogService
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

class DataSetImportValidationJobSpec extends Specification implements DataTest, DataSetImportWorkflowDomainFactory {

    private static final Path BASE_PATH = Paths.get('/base/ab/cd/ef')
    private static final String HEADER = 'name\ttype\talgorithm\tchecksum\tsource\tdestination\tstatus'
    private static final String FILE_VERIFIED = 'file\tfile\tmd5\tdef\t/source/file.txt\tfile/file.txt\tverified'
    private static final String DIRECTORY_VERIFIED = 'directory\tdirectory\tmd5\tabc\t/source/dir\tdirectory/dir\tverified'

    private static final Path FILE_PATH = BASE_PATH.resolve('file/file.txt')
    private static final Path MD5SUM_PATH = BASE_PATH.resolve('file/file.txt.md5')
    private static final Path DIRECTORY_PATH = BASE_PATH.resolve('directory/dir')
    private static final Path REPORT_PATH = BASE_PATH.resolve('copy-check-report.tsv')

    private static final DataSetEntryDto FILE = new DataSetEntryDto(
            keyName: 'file', keyType: KeyType.FILE, source: '/source/file.txt', md5sum: null)
    private static final DataSetEntryDto DIRECTORY = new DataSetEntryDto(
            keyName: 'directory', keyType: KeyType.DIRECTORY, source: '/source/dir', md5sum: null)

    @TempDir
    Path tempDir

    private WorkflowStep workflowStep
    private DataSet dataSet
    private DataSetImportValidationJob job

    @Override
    Class[] getDomainClassesToMock() {
        return [
                DataSet,
                DataType,
                DataTypeVersion,
                Key,
                Ticket,
                WorkflowStep,
        ]
    }

    void setup() {
        workflowStep = createWorkflowStep([
                workflowRun: createWorkflowRun([
                        workflow: findOrCreateDataSetImportWorkflow(),
                ]),
        ])
        dataSet = createDataSet()
        job = new DataSetImportValidationJob()
        job.concreteArtefactService = Mock(ConcreteArtefactService) {
            _ * getOutputArtefact(workflowStep, DataSetImportWorkflow.OUTPUT_DATASET_ROLE) >> dataSet
        }
        job.logService = Mock(LogService)
    }

    @Unroll
    void "getExpectedFiles, when the entries are #name, then return file and md5 file of each FILE entry and the report once"() {
        given:
        mockEntries(entries)
        mockWorkFileServiceForLists()

        expect:
        job.getExpectedFiles(workflowStep) == expected

        where:
        name             | entries           || expected
        'FILE only'      | [FILE]            || [FILE_PATH, MD5SUM_PATH, REPORT_PATH]
        'DIRECTORY only' | [DIRECTORY]       || [REPORT_PATH]
        'both'           | [FILE, DIRECTORY] || [FILE_PATH, MD5SUM_PATH, REPORT_PATH]
    }

    @Unroll
    void "getExpectedDirectories, when the entries are #name, then return the path of each DIRECTORY entry"() {
        given:
        mockEntries(entries)
        mockWorkFileServiceForLists()

        expect:
        job.getExpectedDirectories(workflowStep) == expected

        where:
        name             | entries           || expected
        'FILE only'      | [FILE]            || []
        'DIRECTORY only' | [DIRECTORY]       || [DIRECTORY_PATH]
        'both'           | [FILE, DIRECTORY] || [DIRECTORY_PATH]
    }

    void "doFurtherValidation, when the report verifies all entries, then succeed"() {
        given:
        mockEntries([FILE, DIRECTORY])
        mockReport([
                HEADER,
                'directory\tdirectory\tmd5\tabc\t/source/dir\tdirectory/dir\tverified',
                'file\tfile\tmd5\tdef\t/source/file.txt\tfile/file.txt\tverified',
        ])

        when:
        job.doFurtherValidation(workflowStep)

        then:
        notThrown(ValidationJobFailedException)
    }

    void "doFurtherValidation, when the columns have another order, then find them by their header"() {
        given:
        mockEntries([FILE, DIRECTORY])
        mockReport([
                'status\tdestination\tname',
                'verified\tdirectory/dir\tdirectory',
                'verified\tfile/file.txt\tfile',
        ])

        when:
        job.doFurtherValidation(workflowStep)

        then:
        notThrown(ValidationJobFailedException)
    }

    @Unroll
    void "doFurtherValidation, when #name, then throw a ValidationJobFailedException listing the entry with its reason"() {
        given:
        mockEntries([FILE, DIRECTORY])
        mockReport([HEADER] + rows)

        when:
        job.doFurtherValidation(workflowStep)

        then:
        ValidationJobFailedException e = thrown()
        e.message.contains('does not confirm 1 entries')
        e.message.endsWith("\n${reason}")

        where:
        name                                   | rows                                                                                  || reason
        'an entry has no row'                  | [DIRECTORY_VERIFIED]                                                                  || 'file: missing in the report'
        'an entry has an unexpected status'    | [DIRECTORY_VERIFIED, 'file\tfile\tmd5\tdef\t/source/file.txt\tfile/file.txt\tfailed'] || "file: has the unexpected status 'failed'"
        'a directory has external links'       | [FILE_VERIFIED, 'directory\tdirectory\tmd5\tabc\t/source/dir\tdirectory/dir\tverified-external-links'] ||
                'directory: the directory contains symbolic links pointing outside it (status verified-external-links), ' +
                'so the copy still depends on the source; replace these links by the data they point to and restart'
    }

    void "doFurtherValidation, when the report has no data rows, then throw a ValidationJobFailedException listing all entries"() {
        given:
        mockEntries([FILE, DIRECTORY])
        mockReport([HEADER])

        when:
        job.doFurtherValidation(workflowStep)

        then:
        ValidationJobFailedException e = thrown()
        e.message.contains('does not confirm 2 entries')
        e.message.contains('file: missing in the report')
        e.message.contains('directory: missing in the report')
    }

    void "doFurtherValidation, when a needed column is missing, then throw a ValidationJobFailedException naming it"() {
        given:
        mockEntries([FILE, DIRECTORY])
        mockReport([
                'name\ttype',
                'file\tfile',
        ])

        when:
        job.doFurtherValidation(workflowStep)

        then:
        ValidationJobFailedException e = thrown()
        e.message.contains('has no column status')
    }

    void "saveResult, should do nothing"() {
        given:
        job.dataSetWorkFileService = Mock(DataSetWorkFileService) {
            0 * _
        }

        when:
        job.saveResult(workflowStep)

        then:
        noExceptionThrown()
    }

    private void mockEntries(List<DataSetEntryDto> entries) {
        job.dataSetService = Mock(DataSetService) {
            _ * getEntries(dataSet) >> entries
        }
    }

    private void mockWorkFileServiceForLists() {
        job.dataSetWorkFileService = Mock(DataSetWorkFileService) {
            _ * getPath(dataSet, FILE) >> FILE_PATH
            _ * getMd5sumPath(dataSet, FILE) >> MD5SUM_PATH
            _ * getPath(dataSet, DIRECTORY) >> DIRECTORY_PATH
            _ * getReportPath(dataSet) >> REPORT_PATH
            0 * getMd5sumPath(dataSet, DIRECTORY)
        }
    }

    private void mockReport(List<String> lines) {
        Path report = Files.write(tempDir.resolve('copy-check-report.tsv'), lines)
        job.dataSetWorkFileService = Mock(DataSetWorkFileService) {
            1 * getReportPath(dataSet) >> report
        }
    }
}
