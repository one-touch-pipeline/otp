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
package de.dkfz.tbi.otp.workflowExecution

import grails.gorm.transactions.Rollback
import grails.testing.mixin.integration.Integration
import org.springframework.beans.factory.annotation.Autowired
import spock.lang.Specification

import de.dkfz.tbi.otp.administration.Mail
import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.dataimport.DataSetImportInstance
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.domainFactory.workflowSystem.WorkflowSystemDomainFactory
import de.dkfz.tbi.otp.ngsdata.DomainFactory
import de.dkfz.tbi.otp.tracking.NotificationCreator
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportWorkflow
import de.dkfz.tbi.otp.workflowExecution.decider.AllDecider
import de.dkfz.tbi.otp.workflowExecution.decider.DeciderResult

/**
 * Runs the {@link DataSetImportWorkflowCreatorScheduler} with the real services, to check that the pieces work together.
 */
@Rollback
@Integration
class DataSetImportWorkflowCreatorSchedulerIntegrationSpec extends Specification implements DataImportDomainFactory, WorkflowSystemDomainFactory {

    @Autowired
    DataSetImportWorkflowCreatorScheduler dataSetImportWorkflowCreatorScheduler

    private AllDecider originalAllDecider
    private NotificationCreator originalNotificationCreator

    // the deciders and the error mail (saved in a new transaction, which does not see the test data) are not part of this test
    void setup() {
        originalAllDecider = dataSetImportWorkflowCreatorScheduler.allDecider
        originalNotificationCreator = dataSetImportWorkflowCreatorScheduler.notificationCreator
        dataSetImportWorkflowCreatorScheduler.allDecider = Mock(AllDecider) {
            decide(_) >> new DeciderResult()
        }
    }

    void cleanup() {
        dataSetImportWorkflowCreatorScheduler.allDecider = originalAllDecider
        dataSetImportWorkflowCreatorScheduler.notificationCreator = originalNotificationCreator
    }

    private void setupTicketOptions() {
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.TICKET_SYSTEM_NUMBER_PREFIX, value: 'OTRS')
        DomainFactory.createProcessingOptionLazy(name: ProcessingOption.OptionName.EMAIL_TICKET_SYSTEM, value: 'ticket@example.com')
    }

    private void selectWorkflowVersion(Project project) {
        Workflow workflow = createWorkflow(name: DataSetImportWorkflow.WORKFLOW)
        WorkflowVersion workflowVersion = createWorkflowVersion(apiVersion: createWorkflowApiVersion(workflow: workflow))
        createWorkflowVersionSelector(project: project, seqType: null, workflowVersion: workflowVersion)
    }

    private DataSetImportInstance createInstance(List<DataSet> dataSets) {
        return new DataSetImportInstance(
                ticket: dataSets.first().ticket,
                priority: createProcessingPriority(),
                dataSets: dataSets as Set<DataSet>,
                state: WorkflowCreateState.WAITING,
        ).save(flush: true)
    }

    void "createWorkflowsTask, when the instance is waiting, then a run with an artefact is created for each data set, the state is SUCCESS and a mail is saved"() {
        given:
        setupTicketOptions()
        Project project = createProject()
        selectWorkflowVersion(project)
        List<DataSet> dataSets = [createDataSet(project: project), createDataSet(project: project)]
        DataSetImportInstance instance = createInstance(dataSets)

        when:
        dataSetImportWorkflowCreatorScheduler.createWorkflowsTask(instance.id)

        then:
        DataSetImportInstance.get(instance.id).state == WorkflowCreateState.SUCCESS
        dataSets.every { DataSet dataSet ->
            DataSet.get(dataSet.id).workflowArtefact?.artefactType == ArtefactType.DATA_SET
        }
        dataSets.collect { DataSet.get(it.id).workflowArtefact.producedBy }.toSet().size() == 2
        dataSets.every { DataSet.get(it.id).workflowArtefact.producedBy.workflow.name == DataSetImportWorkflow.WORKFLOW }
        dataSets.every { DataSet.get(it.id).workflowArtefact.producedBy.priority == instance.priority }
        Mail.list().any { it.subject.contains('Workflow created successfully') && it.subject.contains(instance.ticket.ticketNumber) }
    }

    void "createWorkflowsTask, when no workflow version is selected for the project, then the state is FAILED and an error mail is created"() {
        given:
        createWorkflow(name: DataSetImportWorkflow.WORKFLOW)
        DataSetImportInstance instance = createInstance([createDataSet()])
        dataSetImportWorkflowCreatorScheduler.notificationCreator = Mock(NotificationCreator)

        when:
        dataSetImportWorkflowCreatorScheduler.createWorkflowsTask(instance.id)

        then:
        1 * dataSetImportWorkflowCreatorScheduler.notificationCreator.sendDataSetImportWorkflowCreateErrorMail(instance.ticket, instance.id, _) {
            it.message.contains('No version of the workflow')
        }
        DataSetImportInstance.get(instance.id).state == WorkflowCreateState.FAILED
    }
}
