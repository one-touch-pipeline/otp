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
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep
import de.dkfz.tbi.otp.workflowExecution.wes.WesWorkflowType

import java.nio.file.Path
import java.nio.file.Paths

class DataSetImportExecuteWesPipelineJobSpec extends Specification implements DataTest, DataSetImportWorkflowDomainFactory {

    private static final Path BASE_PATH = Paths.get('/base/ab/cd/ef')
    private static final String MD5SUM = '0123456789abcdef0123456789abcdef'

    private static final DataSetEntryDto FILE_WITH_MD5 = new DataSetEntryDto(
            keyName: 'file', keyType: KeyType.FILE, source: '/source/file.txt', md5sum: MD5SUM)
    private static final DataSetEntryDto FILE_WITHOUT_MD5 = new DataSetEntryDto(
            keyName: 'file', keyType: KeyType.FILE, source: '/source/file.txt', md5sum: null)
    private static final DataSetEntryDto DIRECTORY = new DataSetEntryDto(
            keyName: 'directory', keyType: KeyType.DIRECTORY, source: '/source/dir', md5sum: null)

    private WorkflowStep workflowStep
    private DataSet dataSet
    private DataSetImportExecuteWesPipelineJob job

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
        job = new DataSetImportExecuteWesPipelineJob()
        job.concreteArtefactService = Mock(ConcreteArtefactService) {
            _ * getOutputArtefact(workflowStep, DataSetImportWorkflow.OUTPUT_DATASET_ROLE) >> dataSet
        }
        job.dataSetWorkFileService = Mock(DataSetWorkFileService) {
            _ * getPath(dataSet, FILE_WITH_MD5) >> BASE_PATH.resolve('file/file.txt')
            _ * getPath(dataSet, FILE_WITHOUT_MD5) >> BASE_PATH.resolve('file/file.txt')
            _ * getPath(dataSet, DIRECTORY) >> BASE_PATH.resolve('directory/dir')
        }
    }

    void "getRunSpecificParameters, when a FILE has an md5sum, then the entry contains it"() {
        given:
        mockEntries([FILE_WITH_MD5])

        when:
        List<Map<String, String>> copies = fetchCopies()

        then:
        copies == [
                [source: '/source/file.txt', destination: 'file/file.txt', name: 'file', md5: MD5SUM],
        ]
    }

    void "getRunSpecificParameters, when a FILE has no md5sum, then the entry has no md5 key"() {
        given:
        mockEntries([FILE_WITHOUT_MD5])

        when:
        List<Map<String, String>> copies = fetchCopies()

        then:
        copies == [
                [source: '/source/file.txt', destination: 'file/file.txt', name: 'file'],
        ]
        !copies.first().containsKey('md5')
    }

    void "getRunSpecificParameters, when a FILE and a DIRECTORY are given, then return two entries in the order of getEntries"() {
        given:
        mockEntries([FILE_WITH_MD5, DIRECTORY])

        when:
        List<Map<String, String>> copies = fetchCopies()

        then:
        copies*.name == ['file', 'directory']
        copies == [
                [source: '/source/file.txt', destination: 'file/file.txt', name: 'file', md5: MD5SUM],
                [source: '/source/dir', destination: 'directory/dir', name: 'directory'],
        ]
    }

    void "getRunSpecificParameters, should use the base path as outputDir and only relative destinations inside it"() {
        given:
        mockEntries([FILE_WITH_MD5, DIRECTORY])

        when:
        Map<Path, Map<String, Object>> parameters = job.getRunSpecificParameters(workflowStep, BASE_PATH)

        then:
        parameters.keySet() == [BASE_PATH] as Set
        parameters[BASE_PATH].outputDir == BASE_PATH.toString()
        // the default false of nf-copy-check is right, since the base job has just emptied the work folder
        !parameters[BASE_PATH].containsKey('overwriteExisting')
        List<String> destinations = ((List<Map<String, String>>) parameters[BASE_PATH].copies)*.destination
        destinations.size() == 2
        destinations.every { String destination -> !destination.startsWith('/') && !destination.startsWith('..') }
    }

    void "getWorkflowType, should return NEXTFLOW"() {
        expect:
        job.workflowType == WesWorkflowType.NEXTFLOW
    }

    void "shouldWeskitJobSend, should always return true"() {
        expect:
        job.shouldWeskitJobSend(workflowStep)
    }

    private List<Map<String, String>> fetchCopies() {
        return (List<Map<String, String>>) job.getRunSpecificParameters(workflowStep, BASE_PATH)[BASE_PATH].copies
    }

    private void mockEntries(List<DataSetEntryDto> entries) {
        job.dataSetService = Mock(DataSetService) {
            1 * getEntries(dataSet) >> entries
        }
    }
}
