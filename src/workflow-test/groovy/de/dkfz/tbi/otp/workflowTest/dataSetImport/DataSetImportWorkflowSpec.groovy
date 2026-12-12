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
package de.dkfz.tbi.otp.workflowTest.dataSetImport

import groovy.json.JsonOutput
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import de.dkfz.tbi.otp.dataimport.*
import de.dkfz.tbi.otp.domainFactory.workflowSystem.DataSetImportWorkflowDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.utils.CollectionUtils
import de.dkfz.tbi.otp.utils.SessionUtils
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportConditionalFailJob
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportInitializationService
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportValidationJob
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportWorkflow
import de.dkfz.tbi.otp.workflowExecution.*
import de.dkfz.tbi.otp.workflowTest.AbstractWorkflowSpec

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration

/**
 * There is no decider for the data set import: the run is created by the {@link DataSetImportInitializationService}.
 *
 * The test creates its source data itself, so that the same spec can run against the mocked and the real WESkit.
 */
class DataSetImportWorkflowSpec extends AbstractWorkflowSpec implements DataSetImportWorkflowDomainFactory {

    // @Slf4j does not work with Spock containing tests and produces problems in closures
    @SuppressWarnings('PropertyName')
    final static Logger log = LoggerFactory.getLogger(DataSetImportWorkflowSpec)

    private static final String WORKFLOW_VERSION = '1.0.0'

    private static final String FILE_KEY = 'file'
    private static final String DIRECTORY_KEY = 'directory'

    private static final String FILE_CONTENT = 'content of the file to import\n'
    private static final Map<String, String> DIRECTORY_CONTENT = [
            'a.txt'    : 'content of a\n',
            'sub/b.txt': 'content of b\n',
    ].asImmutable()

    private static final String ROW_SCHEMA = """
        {
          "\$schema": "https://json-schema.org/draft/2020-12/schema",
          "type": "object",
          "properties": {
            "project":          { "type": "string", "otpKeyType": "PROJECT" },
            "${FILE_KEY}":      { "type": "string", "otpKeyType": "FILE" },
            "${DIRECTORY_KEY}": { "type": "string", "otpKeyType": "DIRECTORY" },
            "md5":              { "type": "string", "otpKeyType": "MD5SUM", "pattern": "^[0-9a-f]{32}\$" }
          },
          "required": ["project", "${FILE_KEY}", "${DIRECTORY_KEY}", "md5"]
        }
        """

    Class<DataSetImportWorkflow> workflowComponentClass = DataSetImportWorkflow

    DataSetImportInitializationService dataSetImportInitializationService
    DataSetService dataSetService
    DataSetWorkFileService dataSetWorkFileService

    private Path sourceFile
    private Path sourceDirectory
    private DataSet dataSet

    void "test DataSetImport, when all sources are valid, then copy them into the work folder and write the md5 file and the report"() {
        given:
        setupWorkflow()

        when:
        execute()

        then:
        checkImportedData()
    }

    // delete is for file system, not on domain class
    @SuppressWarnings('ExplicitFlushForDeleteRule')
    void "test DataSetImport, when a source is missing, then fail in the conditional fail job before a work folder is created"() {
        given:
        setupWorkflow()
        Files.delete(sourceFile)

        when:
        execute(CheckType.FAILED)

        then:
        WorkflowStep failedStep = fetchFailedStep()
        failedStep.beanName == DataSetImportConditionalFailJob.simpleName.uncapitalize()
        failedStep.workflowError.message.contains(sourceFile.toString())
        failedStep.workflowRun.workFolder == null
    }

    void "test DataSetImport, when the md5sum is wrong, then fail in the validation job with EXECUTOR_ERROR"() {
        given:
        setupWorkflow('0' * 32)

        when:
        execute(CheckType.FAILED)

        then:
        WorkflowStep failedStep = fetchFailedStep()
        failedStep.beanName == DataSetImportValidationJob.simpleName.uncapitalize()
        failedStep.workflowError.message.contains('EXECUTOR_ERROR')
    }

    /**
     * Creates the source data, the data set pointing to it, the version selector and the pending run.
     *
     * @param md5sum the md5sum of the file in the data set, by default the correct one
     */
    private void setupWorkflow(String md5sum = md5Of(FILE_CONTENT)) {
        log.debug("Start setup ${this.class.simpleName}")
        SessionUtils.withTransaction {
            createSourceData()

            Project project = createProject()
            dataSet = createDataSet([
                    project        : project,
                    dataTypeVersion: createDataTypeVersion(rawJsonSchema: ROW_SCHEMA),
                    rawJsonData    : JsonOutput.toJson([
                            project        : project.name,
                            (FILE_KEY)     : sourceFile.toString(),
                            (DIRECTORY_KEY): sourceDirectory.toString(),
                            md5            : md5sum,
                    ]),
            ])
            log.info("Domain data created")

            Workflow workflow = CollectionUtils.exactlyOneElement(Workflow.findAllByName(DataSetImportWorkflow.WORKFLOW))
            WorkflowVersion workflowVersion = CollectionUtils.exactlyOneElement(WorkflowVersion.findAllByApiVersionInListAndWorkflowVersion(
                    WorkflowApiVersion.findAllByWorkflow(workflow), WORKFLOW_VERSION))
            createWorkflowVersionSelector([
                    project        : project,
                    seqType        : null,
                    workflowVersion: workflowVersion,
            ])
            log.info("Fetch workflow version: ${workflowVersion}")

            WorkflowRun run = CollectionUtils.exactlyOneElement(dataSetImportInitializationService.createWorkflowRuns([dataSet]))
            newWorkflowRuns = [run]
            newWorkflowArtefact = [dataSet.workflowArtefact]
        }
        log.debug("Finish setup ${this.class.simpleName}")
    }

    /**
     * Checks the copies, the md5 file, the report and the states. A void method, since Spock would take a closure call in
     * the then block as condition, which fails on its null result.
     */
    private void checkImportedData() {
        SessionUtils.withTransaction {
            DataSet importedDataSet = DataSet.get(dataSet.id)
            Map<String, DataSetEntryDto> entries = dataSetService.getEntries(importedDataSet).collectEntries { [(it.keyName): it] }

            Path copiedFile = dataSetWorkFileService.getPath(importedDataSet, entries[FILE_KEY])
            assert !Files.isSymbolicLink(copiedFile)
            assert Files.readAllBytes(copiedFile) == Files.readAllBytes(sourceFile)
            assert Files.readString(dataSetWorkFileService.getMd5sumPath(importedDataSet, entries[FILE_KEY])) ==
                    "${md5Of(FILE_CONTENT)}  ${sourceFile.fileName}\n"

            Path copiedDirectory = dataSetWorkFileService.getPath(importedDataSet, entries[DIRECTORY_KEY])
            DIRECTORY_CONTENT.each { String relativePath, String content ->
                assert Files.readString(copiedDirectory.resolve(relativePath)) == content
            }

            List<Map<String, String>> report = readReport(dataSetWorkFileService.getReportPath(importedDataSet))
            assert report*.name.sort() == [DIRECTORY_KEY, FILE_KEY]
            assert report*.status.every { it == 'verified' }

            assert importedDataSet.workflowArtefact.producedBy.state == WorkflowRun.State.SUCCESS
            assert importedDataSet.workflowArtefact.state == WorkflowArtefact.State.SUCCESS
        }
    }

    private void createSourceData() {
        sourceFile = additionalDataDirectory.resolve('file.txt')
        sourceDirectory = additionalDataDirectory.resolve('directory')

        String unixGroup = configService.testingGroup
        fileService.createFileWithContent(sourceFile, FILE_CONTENT, unixGroup)
        DIRECTORY_CONTENT.each { String relativePath, String content ->
            fileService.createFileWithContent(sourceDirectory.resolve(relativePath), content, unixGroup)
        }
        log.info("Source data created in ${additionalDataDirectory}")
    }

    private WorkflowStep fetchFailedStep() {
        return SessionUtils.withTransaction {
            WorkflowRun run = WorkflowRun.get(newWorkflowRuns.first().id)
            List<WorkflowStep> steps = run.workflowSteps
            WorkflowStep step = steps.last()
            assert step.state == WorkflowStep.State.FAILED
            assert steps.init().every { it.state == WorkflowStep.State.SUCCESS }: "steps before the failed one: ${steps.init()*.state}"
            // initialize the lazy associations used outside the transaction
            step.workflowError?.message
            step.workflowRun.workFolder
            return step
        }
    }

    private static List<Map<String, String>> readReport(Path report) {
        List<String> lines = Files.readAllLines(report)
        List<String> header = lines.first().split('\t').toList()
        return lines.tail().collect { String line ->
            [header, line.split('\t', -1).toList()].transpose().collectEntries()
        }
    }

    private static String md5Of(String content) {
        return MessageDigest.getInstance('MD5').digest(content.getBytes(StandardCharsets.UTF_8)).encodeHex().toString()
    }

    @Override
    Duration getRunningTimeout() {
        return Duration.ofHours(5)
    }

    @Override
    String getWorkflowName() {
        return DataSetImportWorkflow.WORKFLOW
    }
}
