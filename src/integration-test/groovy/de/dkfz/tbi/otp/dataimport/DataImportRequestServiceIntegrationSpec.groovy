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

import grails.gorm.transactions.Rollback
import grails.testing.mixin.integration.Integration
import groovy.json.JsonOutput
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextHolder
import spock.lang.Specification
import spock.lang.TempDir
import spock.lang.Unroll

import de.dkfz.tbi.otp.administration.Mail
import de.dkfz.tbi.otp.api.security.ApiAuthenticationService
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.infrastructure.FileService
import de.dkfz.tbi.otp.job.processing.RemoteShellHelper
import de.dkfz.tbi.otp.ngsdata.DomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.security.UserAndRoles
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.utils.LocalShellHelper
import de.dkfz.tbi.otp.utils.ProcessOutput
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

import java.nio.file.Files
import java.nio.file.Path

@Rollback
@Integration
class DataImportRequestServiceIntegrationSpec extends Specification implements DataImportDomainFactory, UserAndRoles {

    private static final String FILE_AND_DIR_SCHEMA = '''
        {
          "$schema": "https://json-schema.org/draft/2020-12/schema",
          "type": "object",
          "properties": {
            "project": { "type": "string", "otpKeyType": "PROJECT" },
            "file":    { "type": "string", "otpKeyType": "FILE" },
            "dir":     { "type": "string", "otpKeyType": "DIRECTORY" },
            "md5":     { "type": "string", "otpKeyType": "MD5SUM" }
          },
          "required": ["project", "file"]
        }
        '''

    @Autowired
    DataImportRequestService dataImportRequestService

    @Autowired
    FileService fileService

    @TempDir
    Path tempDir

    private RemoteShellHelper originalRemoteShellHelper

    void setup() {
        originalRemoteShellHelper = fileService.remoteShellHelper
        fileService.remoteShellHelper = Mock(RemoteShellHelper) {
            executeCommandReturnProcessOutput(_) >> { String cmd -> LocalShellHelper.executeAndWait(cmd) }
        }
    }

    private void setupData() {
        createUserAndRoles()
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.TICKET_SYSTEM_NUMBER_PREFIX, value: 'OTRS')
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.EMAIL_TICKET_SYSTEM, value: 'ticket@example.com')
    }

    void cleanup() {
        fileService.remoteShellHelper = originalRemoteShellHelper
    }

    void "submitImportRequest, when valid with new ticket and multiple projects, creates Ticket, RegisterDataSet with highest priority, and queued mail"() {
        given:
        setupData()
        ProcessingPriority lowPriority = createProcessingPriority(priority: 10)
        ProcessingPriority highPriority = createProcessingPriority(priority: 500)
        Project projectLow = createProject(processingPriority: lowPriority)
        Project projectHigh = createProject(processingPriority: highPriority)
        DataTypeVersion version = createDataTypeVersion(rawJsonSchema: FILE_AND_DIR_SCHEMA)

        Path file1 = Files.writeString(tempDir.resolve('sample1.fastq.gz'), 'data1')
        Path file2 = Files.writeString(tempDir.resolve('sample2.fastq.gz'), 'data2')
        Path dataDir = Files.createDirectory(tempDir.resolve('run_dir'))

        String requestJson = JsonOutput.toJson([
                dataType    : version.dataType.name,
                version     : version.dataTypeVersion,
                ticketNumber: 202612010001,
                rows        : [
                        [
                                project: projectLow.name,
                                file   : file1.toAbsolutePath().toString(),
                                dir    : dataDir.toAbsolutePath().toString(),
                                md5    : '0123456789abcdef0123456789abcdef',
                        ],
                        [
                                project: projectHigh.name,
                                file   : file2.toAbsolutePath().toString(),
                        ],
                ],
        ])

        int mailCountBefore = Mail.count()

        when:
        DataImportRequestResult result = doWithApiClient {
            dataImportRequestService.submitImportRequest(requestJson)
        }

        then:
        result.accepted
        result.errors.isEmpty()

        RegisterDataSet saved = RegisterDataSet.get(result.acceptedRequest.registerDataSetId)
        saved != null
        saved.state == WorkflowCreateState.WAITING
        saved.rawJsonData == requestJson
        saved.dataTypeVersion.id == version.id
        saved.priority.id == highPriority.id
        saved.projects*.id as Set == [projectLow.id, projectHigh.id] as Set
        saved.ticket.ticketNumber == '202612010001'
        Ticket.findAllByTicketNumber('202612010001').size() == 1

        Mail.count() == mailCountBefore + 1
        Mail queuedMail = Mail.list().last()
        queuedMail.to as Set == ['ticket@example.com'] as Set
        queuedMail.subject.contains('OTRS#202612010001')
        queuedMail.subject.contains(version.dataType.name)
        queuedMail.body.contains('202612010001')
        queuedMail.body.contains(projectLow.name)
        queuedMail.body.contains(projectHigh.name)
    }

    void "submitImportRequest, when ticket already exists, reuses existing ticket"() {
        given:
        setupData()
        Ticket existingTicket = createTicket(ticketNumber: '202612010002')
        Project project = createProject()
        DataTypeVersion version = createDataTypeVersion()
        Path file = Files.writeString(tempDir.resolve('sample.txt'), 'content')

        String requestJson = JsonOutput.toJson([
                dataType    : version.dataType.name,
                version     : version.dataTypeVersion,
                ticketNumber: 202612010002,
                rows        : [
                        [project: project.name, file: file.toAbsolutePath().toString()],
                ],
        ])

        when:
        DataImportRequestResult result = doWithApiClient {
            dataImportRequestService.submitImportRequest(requestJson)
        }

        then:
        result.accepted
        RegisterDataSet.get(result.acceptedRequest.registerDataSetId).ticket.id == existingTicket.id
        Ticket.findAllByTicketNumber('202612010002').size() == 1
    }

    @Unroll
    void "submitImportRequest, when a project is #state, rejects it and persists nothing"() {
        given:
        setupData()
        Project openProject = createProject()
        Project otherProject = createProject(state: state)
        DataTypeVersion version = createDataTypeVersion()
        Path file = Files.writeString(tempDir.resolve('sample.txt'), 'content')
        int registerCountBefore = RegisterDataSet.count()
        int ticketCountBefore = Ticket.count()
        int mailCountBefore = Mail.count()

        String requestJson = JsonOutput.toJson([
                dataType    : version.dataType.name,
                version     : version.dataTypeVersion,
                ticketNumber: 202612010004,
                rows        : [
                        [project: openProject.name, file: file.toAbsolutePath().toString()],
                        [project: otherProject.name, file: file.toAbsolutePath().toString()],
                ],
        ])

        when:
        DataImportRequestResult result = doWithApiClient {
            dataImportRequestService.submitImportRequest(requestJson)
        }

        then:
        !result.accepted
        result.errors.collect { [it.code, it.location] } == [[DataImportRequestService.PROJECT_NOT_OPEN, '#/rows/1/project']]
        result.errors*.message.every { it.contains(otherProject.name) }
        RegisterDataSet.count() == registerCountBefore
        Ticket.count() == ticketCountBefore
        Mail.count() == mailCountBefore

        where:
        state << [Project.State.CLOSED, Project.State.ARCHIVED, Project.State.DELETED]
    }

    void "submitImportRequest, when envelope is invalid, rejects with envelope errors and persists nothing"() {
        given:
        setupData()
        int registerCountBefore = RegisterDataSet.count()
        int ticketCountBefore = Ticket.count()
        int mailCountBefore = Mail.count()

        when:
        DataImportRequestResult result = doWithApiClient {
            dataImportRequestService.submitImportRequest('{"dataType": "ONT"}')
        }

        then:
        !result.accepted
        result.acceptedRequest == null
        !result.errors.isEmpty()
        result.errors.every { it.message }
        RegisterDataSet.count() == registerCountBefore
        Ticket.count() == ticketCountBefore
        Mail.count() == mailCountBefore
    }

    void "submitImportRequest, when dataType or version is unknown, rejects with meaningful error"() {
        given:
        setupData()
        DataTypeVersion existing = createDataTypeVersion()
        String unknownTypeJson = JsonOutput.toJson([
                dataType    : 'NonExistentType',
                version     : 1,
                ticketNumber: 999,
                rows        : [[project: 'p', file: '/a']],
        ])
        String unknownVersionJson = JsonOutput.toJson([
                dataType    : existing.dataType.name,
                version     : existing.dataTypeVersion + 99,
                ticketNumber: 999,
                rows        : [[project: 'p', file: '/a']],
        ])

        when:
        DataImportRequestResult typeResult = doWithApiClient {
            dataImportRequestService.submitImportRequest(unknownTypeJson)
        }
        DataImportRequestResult versionResult = doWithApiClient {
            dataImportRequestService.submitImportRequest(unknownVersionJson)
        }

        then:
        !typeResult.accepted
        typeResult.errors.size() == 1
        typeResult.errors[0].code == DataImportRequestService.UNKNOWN_DATA_TYPE
        typeResult.errors[0].location == '#/dataType'
        typeResult.errors[0].message.contains('NonExistentType')

        !versionResult.accepted
        versionResult.errors.size() == 1
        versionResult.errors[0].code == DataImportRequestService.UNKNOWN_DATA_TYPE_VERSION
        versionResult.errors[0].location == '#/version'
        versionResult.errors[0].message.contains(existing.dataType.name)
    }

    void "submitImportRequest, when projects and paths have multiple errors across rows, collects all errors and persists nothing"() {
        given:
        setupData()
        Project validProject = createProject()
        DataTypeVersion version = createDataTypeVersion(rawJsonSchema: FILE_AND_DIR_SCHEMA)

        Path realFile = Files.writeString(tempDir.resolve('real.txt'), 'ok')
        Path realDir = Files.createDirectory(tempDir.resolve('real_dir'))
        Path unreadableFile = Files.writeString(tempDir.resolve('unreadable.txt'), 'secret')
        Path missingFile = tempDir.resolve('does_not_exist.txt')

        fileService.remoteShellHelper = Mock(RemoteShellHelper) {
            executeCommandReturnProcessOutput(_) >> { String cmd ->
                if (cmd.contains('unreadable.txt')) {
                    return new ProcessOutput('', '', 1)
                }
                return LocalShellHelper.executeAndWait(cmd)
            }
        }

        String requestJson = JsonOutput.toJson([
                dataType    : version.dataType.name,
                version     : version.dataTypeVersion,
                ticketNumber: 202612010099,
                rows        : [
                        [
                                project: 'UnknownProjectA',
                                file   : missingFile.toAbsolutePath().toString(),
                                dir    : realFile.toAbsolutePath().toString(),
                        ],
                        [
                                project: validProject.name,
                                file   : realDir.toAbsolutePath().toString(),
                        ],
                        [
                                project: 'UnknownProjectB',
                                file   : unreadableFile.toAbsolutePath().toString(),
                        ],
                ],
        ])

        int registerCountBefore = RegisterDataSet.count()
        int ticketCountBefore = Ticket.count()
        int mailCountBefore = Mail.count()

        when:
        DataImportRequestResult result = doWithApiClient {
            dataImportRequestService.submitImportRequest(requestJson)
        }

        then:
        !result.accepted
        result.acceptedRequest == null
        result.errors.collect { [it.code, it.location] } as Set == [
                [DataImportRequestService.UNKNOWN_PROJECT, '#/rows/0/project'],
                [DataImportRequestService.UNKNOWN_PROJECT, '#/rows/2/project'],
                [DataImportRequestService.PATH_NOT_FOUND, '#/rows/0/file'],
                [DataImportRequestService.PATH_NOT_A_DIRECTORY, '#/rows/0/dir'],
                [DataImportRequestService.PATH_NOT_A_FILE, '#/rows/1/file'],
                [DataImportRequestService.PATH_NOT_READABLE, '#/rows/2/file'],
        ] as Set
        result.errors.every { it.message }

        RegisterDataSet.count() == registerCountBefore
        Ticket.count() == ticketCountBefore
        Mail.count() == mailCountBefore
    }

    void "submitImportRequest, when called by an OTP user instead of the API client, denies access"() {
        given:
        setupData()

        when:
        doWithAuth(OPERATOR) {
            dataImportRequestService.submitImportRequest('{}')
        }

        then:
        thrown(AccessDeniedException)
    }

    private static <T> T doWithApiClient(Closure<T> closure) {
        SecurityContext original = SecurityContextHolder.context
        SecurityContext context = SecurityContextHolder.createEmptyContext()
        context.authentication = UsernamePasswordAuthenticationToken.authenticated(
                ApiAuthenticationService.API_CLIENT_NAME, null, [new SimpleGrantedAuthority(ApiAuthenticationService.ROLE_API_CLIENT)])
        SecurityContextHolder.context = context
        try {
            return closure()
        } finally {
            SecurityContextHolder.context = original
        }
    }
}
