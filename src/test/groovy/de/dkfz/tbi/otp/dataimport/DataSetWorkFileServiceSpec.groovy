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
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.domainFactory.workflowSystem.DataSetImportWorkflowDomainFactory
import de.dkfz.tbi.otp.filestore.FilestoreService
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority
import de.dkfz.tbi.otp.workflowExecution.WorkflowArtefact
import de.dkfz.tbi.otp.workflowExecution.WorkflowRun

import java.nio.file.Path
import java.nio.file.Paths

class DataSetWorkFileServiceSpec extends Specification implements ServiceUnitTest<DataSetWorkFileService>, DataTest,
        DataSetImportWorkflowDomainFactory {

    private static final Path BASE_PATH = Paths.get('/base/ab/cd/ef')

    private static final DataSetEntryDto FILE_ENTRY = new DataSetEntryDto(
            keyName: 'file', keyType: KeyType.FILE, source: '/path/to/file.txt', md5sum: '0123456789abcdef0123456789abcdef')

    private static final DataSetEntryDto DIRECTORY_ENTRY = new DataSetEntryDto(
            keyName: 'directory', keyType: KeyType.DIRECTORY, source: '/path/to/sourceDirectory', md5sum: null)

    private WorkflowRun run
    private DataSet dataSet

    @Override
    Class<?>[] getDomainClassesToMock() {
        return [
                DataSet,
                DataType,
                DataTypeVersion,
                Key,
                ProcessingPriority,
                Project,
                Ticket,
                WorkflowArtefact,
                WorkflowRun,
        ]
    }

    void setup() {
        run = new WorkflowRun()
        dataSet = createDataSet([workflowArtefact: new WorkflowArtefact(producedBy: run)], false)
    }

    void "getDirectoryPath, when called, then return the folder of the key in the work folder"() {
        given:
        mockFilestoreService(1)

        expect:
        service.getDirectoryPath(dataSet, FILE_ENTRY) == Paths.get('/base/ab/cd/ef/file')
    }

    void "getPath, when called for a FILE entry, then return the file in the folder of the key"() {
        given:
        mockFilestoreService(1)

        expect:
        service.getPath(dataSet, FILE_ENTRY) == Paths.get('/base/ab/cd/ef/file/file.txt')
    }

    void "getPath, when called for a DIRECTORY entry, then return the directory in the folder of the key"() {
        given:
        mockFilestoreService(1)

        expect:
        service.getPath(dataSet, DIRECTORY_ENTRY) == Paths.get('/base/ab/cd/ef/directory/sourceDirectory')
    }

    void "getMd5sumPath, when called for a FILE entry, then return the md5 file next to the file"() {
        given:
        mockFilestoreService(1)

        expect:
        service.getMd5sumPath(dataSet, FILE_ENTRY) == Paths.get('/base/ab/cd/ef/file/file.txt.md5')
    }

    @Unroll
    void "getDirectoryPath, when the entry #name, then throw an IllegalArgumentException without touching the work folder"() {
        given:
        mockFilestoreService(0)

        when:
        service.getDirectoryPath(dataSet, new DataSetEntryDto(keyName: keyName, keyType: keyType, source: '/path/to/file.txt', md5sum: null))

        then:
        IllegalArgumentException e = thrown()
        e.message.contains(message)

        where:
        name                         | keyName      | keyType           || message
        'is of type DATA'            | 'sampleId'   | KeyType.DATA      || 'is of type DATA'
        'leaves the work folder'     | '..'         | KeyType.FILE      || "'..' is not a valid folder name"
        'is the work folder itself'  | '.'          | KeyType.DIRECTORY || "'.' is not a valid folder name"
        'contains a separator'       | '../escape'  | KeyType.FILE      || "'../escape' is not a valid folder name"
        'contains a space'           | 'my file'    | KeyType.FILE      || "'my file' is not a valid folder name"
    }

    void "getMd5sumPath, when called for a DIRECTORY entry, then throw an IllegalArgumentException"() {
        given:
        mockFilestoreService(0)

        when:
        service.getMd5sumPath(dataSet, DIRECTORY_ENTRY)

        then:
        thrown(IllegalArgumentException)
    }

    void "getReportPath, when called, then return the report in the work folder"() {
        given:
        mockFilestoreService(1)

        expect:
        service.getReportPath(dataSet) == Paths.get('/base/ab/cd/ef/copy-check-report.tsv')
    }

    @Unroll
    void "getReportPath, when the data set has #name, then throw an IllegalStateException"() {
        given:
        mockFilestoreService(0)
        DataSet dataSetWithoutRun = createDataSet([workflowArtefact: workflowArtefact], false)

        when:
        service.getReportPath(dataSetWithoutRun)

        then:
        thrown(IllegalStateException)

        where:
        name                         | workflowArtefact
        'no workflow artefact'       | null
        'an artefact without a run'  | new WorkflowArtefact()
    }

    private void mockFilestoreService(int expectedCalls) {
        service.filestoreService = Mock(FilestoreService) {
            expectedCalls * getWorkFolderPath(run) >> BASE_PATH
            0 * _
        }
    }
}
