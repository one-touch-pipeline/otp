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
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.administration.Mail
import de.dkfz.tbi.otp.administration.MailHelperService
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.ngsdata.DomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

@Rollback
@Integration
class RegisterDataSetServiceIntegrationSpec extends Specification implements DataImportDomainFactory {

    private static final String OPTIONAL_PROJECT_SCHEMA = '''
        {
          "$schema": "https://json-schema.org/draft/2020-12/schema",
          "type": "object",
          "properties": {
            "project": { "type": "string", "otpKeyType": "PROJECT" },
            "file":    { "type": "string", "otpKeyType": "FILE" }
          },
          "required": ["file"]
        }
        '''

    private static final String TWO_PROJECTS_SCHEMA = '''
        {
          "$schema": "https://json-schema.org/draft/2020-12/schema",
          "type": "object",
          "properties": {
            "project":  { "type": "string", "otpKeyType": "PROJECT" },
            "project2": { "type": "string", "otpKeyType": "PROJECT" },
            "file":     { "type": "string", "otpKeyType": "FILE" }
          },
          "required": ["file"]
        }
        '''

    @Autowired
    RegisterDataSetService registerDataSetService

    @Autowired
    SessionFactory sessionFactory

    private void setupTicketOptions() {
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.TICKET_SYSTEM_NUMBER_PREFIX, value: 'OTRS')
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.EMAIL_TICKET_SYSTEM, value: 'ticket@example.com')
    }

    private RegisterDataSet createWaiting(Map properties = [:]) {
        return createRegisterDataSet([state: WorkflowCreateState.WAITING] + properties)
    }

    private void makeOld(RegisterDataSet registerDataSet, int days) {
        sessionFactory.currentSession.createNativeQuery(
                "update register_data_set set last_updated = :date where id = :id"
        ).setParameter('date', new Date(System.currentTimeMillis() - days * 24L * 3600L * 1000L)).setParameter('id', registerDataSet.id).executeUpdate()
        sessionFactory.currentSession.clear()
    }

    void "nextWaitingRegisterDataSet returns the one with the highest priority, then the lowest id"() {
        given:
        ProcessingPriority low = createProcessingPriority(priority: 1)
        ProcessingPriority high = createProcessingPriority(priority: 100)
        createWaiting(priority: low)
        RegisterDataSet firstHigh = createWaiting(priority: high)
        createWaiting(priority: high)

        expect:
        registerDataSetService.nextWaitingRegisterDataSet().id == firstHigh.id
    }

    void "nextWaitingRegisterDataSet returns null if nothing is waiting"() {
        given:
        createRegisterDataSet(state: WorkflowCreateState.SUCCESS)
        createRegisterDataSet(state: WorkflowCreateState.PROCESSING)

        expect:
        registerDataSetService.nextWaitingRegisterDataSet() == null
    }

    void "nextWaitingRegisterDataSet skips entries with a project overlapping with an entry in state PROCESSING"() {
        given:
        Project shared = createProject()
        Project other = createProject()
        createRegisterDataSet(state: WorkflowCreateState.PROCESSING, projects: [shared, createProject()] as Set<Project>)
        createWaiting(projects: [shared] as Set<Project>, priority: createProcessingPriority(priority: 1000))
        RegisterDataSet free = createWaiting(projects: [other] as Set<Project>)

        expect:
        registerDataSetService.nextWaitingRegisterDataSet().id == free.id
    }

    void "nextWaitingRegisterDataSet ignores the projects of entries not in the state PROCESSING"() {
        given:
        Project shared = createProject()
        createRegisterDataSet(state: WorkflowCreateState.SUCCESS, projects: [shared] as Set<Project>)
        RegisterDataSet waiting = createWaiting(projects: [shared] as Set<Project>)

        expect:
        registerDataSetService.nextWaitingRegisterDataSet().id == waiting.id
    }

    void "countProcessingRegisterDataSets counts only the entries in the state PROCESSING"() {
        given:
        createRegisterDataSet(state: WorkflowCreateState.PROCESSING)
        createRegisterDataSet(state: WorkflowCreateState.PROCESSING)
        createRegisterDataSet(state: WorkflowCreateState.WAITING)
        createRegisterDataSet(state: WorkflowCreateState.FAILED)

        expect:
        registerDataSetService.countProcessingRegisterDataSets() == 2
    }

    void "updateState changes the state"() {
        given:
        RegisterDataSet registerDataSet = createWaiting()

        when:
        registerDataSetService.updateState(registerDataSet.id, WorkflowCreateState.PROCESSING)

        then:
        registerDataSet.refresh().state == WorkflowCreateState.PROCESSING
    }

    void "updateState increments the version for the optimistic locking"() {
        given:
        RegisterDataSet registerDataSet = createWaiting()
        long versionBefore = registerDataSet.version

        when:
        registerDataSetService.updateState(registerDataSet.id, WorkflowCreateState.PROCESSING)

        then:
        registerDataSet.refresh().version == versionBefore + 1
    }

    void "updateState sets lastUpdated, which the cleanup relies on"() {
        given:
        RegisterDataSet registerDataSet = createWaiting()
        makeOld(registerDataSet, 30)

        when:
        registerDataSetService.updateState(registerDataSet.id, WorkflowCreateState.FAILED)
        registerDataSetService.deleteOldRegisterDataSets(28)

        then:
        RegisterDataSet.exists(registerDataSet.id)
    }

    void "updateState, when the entry does not exist, throws an exception"() {
        when:
        registerDataSetService.updateState(-1L, WorkflowCreateState.FAILED)

        then:
        IllegalArgumentException e = thrown()
        e.message.contains('-1')
    }

    void "changeProcessToWait resets only the entries in the state PROCESSING"() {
        given:
        RegisterDataSet processing = createRegisterDataSet(state: WorkflowCreateState.PROCESSING)
        RegisterDataSet success = createRegisterDataSet(state: WorkflowCreateState.SUCCESS)
        RegisterDataSet failed = createRegisterDataSet(state: WorkflowCreateState.FAILED)

        when:
        registerDataSetService.changeProcessToWait()

        then:
        processing.refresh().state == WorkflowCreateState.WAITING
        success.refresh().state == WorkflowCreateState.SUCCESS
        failed.refresh().state == WorkflowCreateState.FAILED
    }

    void "registerDataSets saves a DataSet per row with the project of the row, sets the state to SUCCESS, and instances the success mail"() {
        given:
        setupTicketOptions()
        Project project1 = createProject(name: 'project_a')
        Project project2 = createProject(name: 'project_b')
        Ticket ticket = createTicket()
        DataTypeVersion version = createDataTypeVersion()
        RegisterDataSet registerDataSet = createRegisterDataSet(
                ticket: ticket,
                dataTypeVersion: version,
                state: WorkflowCreateState.PROCESSING,
                projects: [project1, project2] as Set<Project>,
                rawJsonData: JsonOutput.toJson([
                        dataType    : version.dataType.name,
                        version     : version.dataTypeVersion,
                        ticketNumber: new BigInteger(ticket.ticketNumber),
                        rows        : [
                                [project: 'project_a', file: '/path/a.txt'],
                                [project: 'project_b', file: '/path/b.txt'],
                                [project: 'project_a', file: '/path/c.txt'],
                        ],
                ]),
        )

        when:
        registerDataSetService.registerDataSets(registerDataSet.id)

        then:
        List<DataSet> dataSets = DataSet.findAllByTicket(ticket, [sort: 'id'])
        dataSets*.project == [project1, project2, project1]
        dataSets*.dataTypeVersion.every { it == version }
        dataSets.collect { new groovy.json.JsonSlurper().parseText(it.rawJsonData).file } == ['/path/a.txt', '/path/b.txt', '/path/c.txt']
        registerDataSet.refresh().state == WorkflowCreateState.SUCCESS
        List<DataSetImportInstance> instances = DataSetImportInstance.list()
        instances.size() == 1
        instances.first().ticket == ticket
        instances.first().priority == registerDataSet.priority
        instances.first().state == WorkflowCreateState.WAITING
        instances.first().dataSets*.id.sort() == dataSets*.id.sort()
        Mail mail = Mail.list().find { it.subject.contains('registered') }
        mail.subject.contains(ticket.ticketNumber)
        mail.body.contains('Registered data sets: 3')
    }

    void "registerDataSets, when a row has no known project, throws an exception and saves no data set"() {
        given:
        Project project = createProject(name: 'project_a')
        Ticket ticket = createTicket()
        DataTypeVersion version = createDataTypeVersion()
        RegisterDataSet registerDataSet = createRegisterDataSet(
                ticket: ticket,
                dataTypeVersion: version,
                state: WorkflowCreateState.PROCESSING,
                projects: [project] as Set<Project>,
                rawJsonData: JsonOutput.toJson([
                        dataType    : version.dataType.name,
                        version     : version.dataTypeVersion,
                        ticketNumber: new BigInteger(ticket.ticketNumber),
                        rows        : [[project: 'unknown', file: '/path/a.txt']],
                ]),
        )

        when:
        registerDataSetService.registerDataSets(registerDataSet.id)

        then:
        IllegalStateException e = thrown()
        e.message.contains("'unknown'")
        DataSetImportInstance.count() == 0
        registerDataSet.refresh().state == WorkflowCreateState.PROCESSING
    }

    // the validation of a data type version requires exactly one key of the type PROJECT and that it is required, so the check of the
    // registration is only reachable with a data type version saved without validation
    @Unroll
    void "registerDataSets, when a row has #description, throws and saves no data set"() {
        given:
        Project projectA = createProject(name: 'project_a')
        Project projectB = createProject(name: 'project_b')
        Ticket ticket = createTicket()
        DataTypeVersion version = createDataTypeVersion([rawJsonSchema: schema], false)
        version.save(validate: false, flush: true)
        RegisterDataSet registerDataSet = createRegisterDataSet([
                ticket         : ticket,
                dataTypeVersion: version,
                state          : WorkflowCreateState.PROCESSING,
                projects       : [projectA, projectB] as Set<Project>,
                rawJsonData    : JsonOutput.toJson([
                        dataType    : version.dataType.name,
                        version     : version.dataTypeVersion,
                        ticketNumber: new BigInteger(ticket.ticketNumber),
                        rows        : [row],
                ]),
        ], false)
        registerDataSet.save(validate: false, flush: true)

        when:
        registerDataSetService.registerDataSets(registerDataSet.id)

        then:
        IllegalStateException e = thrown()
        e.message.contains('needs exactly one value of the key type PROJECT')
        e.message.contains("but has ${count}")
        DataSet.count() == 0
        DataSetImportInstance.count() == 0
        registerDataSet.refresh().state == WorkflowCreateState.PROCESSING

        where:
        description               | schema                  | row                                                                      || count
        'no project value'        | OPTIONAL_PROJECT_SCHEMA | [file: '/path/a.txt']                                                    || 0
        'two project values'      | TWO_PROJECTS_SCHEMA     | [project: 'project_a', project2: 'project_b', file: '/path/a.txt']       || 2
    }

    void "registerDataSets, when the entry does not exist, throws an exception"() {
        when:
        registerDataSetService.registerDataSets(-1L)

        then:
        IllegalArgumentException e = thrown()
        e.message.contains('-1')
        DataSet.count() == 0
    }

    void "sendRegisterErrorMail, when the entry does not exist, throws an exception and sends no mail"() {
        given:
        MailHelperService originalMailHelperService = registerDataSetService.mailHelperService
        registerDataSetService.mailHelperService = Mock(MailHelperService)

        when:
        registerDataSetService.sendRegisterErrorMail(-1L, new RuntimeException("something broke"))

        then:
        IllegalArgumentException e = thrown()
        e.message.contains('-1')
        0 * registerDataSetService.mailHelperService._

        cleanup:
        registerDataSetService.mailHelperService = originalMailHelperService
    }

    // the error mail is saved in a new transaction, which does not see the data of this test, so the mail helper is mocked
    void "sendRegisterErrorMail instances a mail with the ticket, the retry command and the stack trace"() {
        given:
        setupTicketOptions()
        RegisterDataSet registerDataSet = createRegisterDataSet(state: WorkflowCreateState.FAILED)
        String capturedSubject = null
        String capturedBody = null
        MailHelperService originalMailHelperService = registerDataSetService.mailHelperService
        registerDataSetService.mailHelperService = Mock(MailHelperService) {
            1 * saveErrorMailInNewTransaction(_, _) >> { String subject, String body ->
                capturedSubject = subject
                capturedBody = body
                return null
            }
        }

        when:
        registerDataSetService.sendRegisterErrorMail(registerDataSet.id, new RuntimeException("something broke"))

        then:
        capturedSubject.contains(registerDataSet.ticket.ticketNumber)
        capturedSubject.contains('failed')
        capturedBody.contains("registerDataSetService.updateState(${registerDataSet.id}L")
        capturedBody.contains("something broke")

        cleanup:
        registerDataSetService.mailHelperService = originalMailHelperService
    }

    void "deleteOldRegisterDataSets deletes only SUCCESS and FAILED entries older than the delay"() {
        given:
        RegisterDataSet oldSuccess = createRegisterDataSet(state: WorkflowCreateState.SUCCESS)
        RegisterDataSet oldFailed = createRegisterDataSet(state: WorkflowCreateState.FAILED)
        RegisterDataSet oldWaiting = createRegisterDataSet(state: WorkflowCreateState.WAITING)
        RegisterDataSet oldProcessing = createRegisterDataSet(state: WorkflowCreateState.PROCESSING)
        RegisterDataSet recentSuccess = createRegisterDataSet(state: WorkflowCreateState.SUCCESS)
        [oldSuccess, oldFailed, oldWaiting, oldProcessing].each { makeOld(it, 29) }

        when:
        registerDataSetService.deleteOldRegisterDataSets(28)

        then:
        !RegisterDataSet.exists(oldSuccess.id)
        !RegisterDataSet.exists(oldFailed.id)
        RegisterDataSet.exists(oldWaiting.id)
        RegisterDataSet.exists(oldProcessing.id)
        RegisterDataSet.exists(recentSuccess.id)
    }
}
