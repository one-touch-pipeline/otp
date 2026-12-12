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
import spock.lang.IgnoreIf
import spock.lang.Requires
import spock.lang.Specification
import spock.lang.TempDir
import spock.lang.Unroll

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.dataimport.DataSetEntryDto
import de.dkfz.tbi.otp.dataimport.DataSetService
import de.dkfz.tbi.otp.dataimport.DataType
import de.dkfz.tbi.otp.dataimport.DataTypeVersion
import de.dkfz.tbi.otp.dataimport.Key
import de.dkfz.tbi.otp.dataimport.KeyType
import de.dkfz.tbi.otp.domainFactory.workflowSystem.DataSetImportWorkflowDomainFactory
import de.dkfz.tbi.otp.infrastructure.FileService
import de.dkfz.tbi.otp.job.processing.FileSystemService
import de.dkfz.tbi.otp.job.processing.RemoteShellHelper
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.utils.LocalShellHelper
import de.dkfz.tbi.otp.workflow.ConcreteArtefactService
import de.dkfz.tbi.otp.workflow.shared.WorkflowException
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission

@IgnoreIf({ System.getProperty("os.name").toLowerCase().contains("windows") })
class DataSetImportConditionalFailJobSpec extends Specification implements DataTest, DataSetImportWorkflowDomainFactory {

    @TempDir
    Path tempDir

    private WorkflowStep workflowStep
    private DataSet dataSet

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
    }

    void "check, when a valid file and a valid directory are given, then succeed"() {
        given:
        DataSetImportConditionalFailJob job = createJob([
                fileEntry(createFile('file.txt', 'content')),
                directoryEntry(Files.createDirectory(tempDir.resolve('directory'))),
        ])

        when:
        job.check(workflowStep)

        then:
        notThrown(WorkflowException)
    }

    void "check, when the file is a symbolic link to a file, then succeed, since nf-copy-check copies the content of the target"() {
        given:
        Path link = Files.createSymbolicLink(tempDir.resolve('link.txt'), createFile('target.txt', 'content'))
        DataSetImportConditionalFailJob job = createJob([fileEntry(link)])

        when:
        job.check(workflowStep)

        then:
        notThrown(WorkflowException)
    }

    void "check, when the data set has no entries, then throw a WorkflowException"() {
        given:
        DataSetImportConditionalFailJob job = createJob([])

        when:
        job.check(workflowStep)

        then:
        WorkflowException e = thrown()
        e.message.contains('has nothing to copy')
    }

    @Unroll
    void "check, when #name, then throw a WorkflowException naming the key, the path and the problem"() {
        given:
        Path source = createSource(tempDir)
        DataSetImportConditionalFailJob job = createJob([new DataSetEntryDto(
                keyName: keyType.name().toLowerCase(), keyType: keyType, source: source.toString(), md5sum: null)])

        when:
        job.check(workflowStep)

        then:
        WorkflowException e = thrown()
        e.message.contains("${keyType.name().toLowerCase()}: ${source} ${problem}")

        where:
        name                                | keyType           | problem                | createSource
        'the file does not exist'           | KeyType.FILE      | 'does not exist'       | { Path dir -> dir.resolve('missing.txt') }
        'the file is a dangling link'       | KeyType.FILE      | 'does not exist'       | { Path dir -> Files.createSymbolicLink(dir.resolve('dangling'), dir.resolve('missing.txt')) }
        'the path of a FILE is a directory' | KeyType.FILE      | 'is not a file'        | { Path dir -> Files.createDirectory(dir.resolve('directory')) }
        'the file has no content'           | KeyType.FILE      | 'has no content'       | { Path dir -> Files.writeString(dir.resolve('empty.txt'), '') }
        'the directory does not exist'      | KeyType.DIRECTORY | 'does not exist'       | { Path dir -> dir.resolve('missing') }
        'the path of a DIRECTORY is a file' | KeyType.DIRECTORY | 'is not a directory'   | { Path dir -> Files.writeString(dir.resolve('file.txt'), 'content') }
        'the directory is a symbolic link'  | KeyType.DIRECTORY | 'is a symbolic link'   | { Path dir ->
            Files.createSymbolicLink(dir.resolve('link'), Files.createDirectory(dir.resolve('target')))
        }
    }

    // root can read every file, so the check cannot fail for root
    @Requires({ System.getProperty('user.name') != 'root' })
    void "check, when the file is not readable, then throw a WorkflowException"() {
        given:
        Path file = createFile('unreadable.txt', 'content')
        Files.setPosixFilePermissions(file, [] as Set<PosixFilePermission>)
        DataSetImportConditionalFailJob job = createJob([fileEntry(file)])

        when:
        job.check(workflowStep)

        then:
        WorkflowException e = thrown()
        e.message.contains("file: ${file} is not readable")
    }

    void "check, when two sources have problems, then throw one WorkflowException listing both"() {
        given:
        Path missingFile = tempDir.resolve('missing.txt')
        Path fileAsDirectory = createFile('file.txt', 'content')
        DataSetImportConditionalFailJob job = createJob([fileEntry(missingFile), directoryEntry(fileAsDirectory)])

        when:
        job.check(workflowStep)

        then:
        WorkflowException e = thrown()
        e.message.contains('The following 2 sources')
        e.message.contains("file: ${missingFile} does not exist")
        e.message.contains("directory: ${fileAsDirectory} is not a directory")
    }

    private DataSetImportConditionalFailJob createJob(List<DataSetEntryDto> entries) {
        FileService fileService = new FileService()
        fileService.remoteShellHelper = Mock(RemoteShellHelper) {
            _ * executeCommandReturnProcessOutput(_) >> { String cmd -> LocalShellHelper.executeAndWait(cmd) }
        }
        FileSystemService fileSystemService = Mock(FileSystemService) {
            _ * getRemoteFileSystem() >> FileSystems.default
        }

        DataSetImportConditionalFailJob job = new DataSetImportConditionalFailJob(fileService, fileSystemService)
        job.concreteArtefactService = Mock(ConcreteArtefactService) {
            _ * getOutputArtefact(workflowStep, DataSetImportWorkflow.OUTPUT_DATASET_ROLE) >> dataSet
        }
        job.dataSetService = Mock(DataSetService) {
            1 * getEntries(dataSet) >> entries
        }
        return job
    }

    private Path createFile(String name, String content) {
        return Files.writeString(tempDir.resolve(name), content)
    }

    private static DataSetEntryDto fileEntry(Path source) {
        return new DataSetEntryDto(keyName: 'file', keyType: KeyType.FILE, source: source.toString(), md5sum: null)
    }

    private static DataSetEntryDto directoryEntry(Path source) {
        return new DataSetEntryDto(keyName: 'directory', keyType: KeyType.DIRECTORY, source: source.toString(), md5sum: null)
    }
}
