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

import de.dkfz.tbi.otp.dataimport.*
import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.tracking.NotificationCreator
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.utils.MessageSourceService
import de.dkfz.tbi.otp.utils.exceptions.OtpRuntimeException
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportInitializationService
import de.dkfz.tbi.otp.workflow.shared.FailedLoadingDbObjectException
import de.dkfz.tbi.otp.workflowExecution.decider.AllDecider
import de.dkfz.tbi.otp.workflowExecution.decider.DeciderResult

class DataSetImportWorkflowCreatorSchedulerSpec extends AbstractWorkflowCreatorSchedulerSpec implements DataImportDomainFactory {

    @Override
    List<Class> getDomainClasses() {
        return [
                DataSet,
                DataSetImportInstance,
                DataType,
                DataTypeVersion,
                Key,
                ProcessingPriority,
                Ticket,
        ]
    }

    DataSetImportInstance importInstance
    DataSet dataSetA
    DataSet dataSetB

    @Override
    Long getImportId() {
        return importInstance.id
    }

    void setup() {
        dataSetA = createDataSet()
        dataSetB = createDataSet()
        importInstance = new DataSetImportInstance(
                ticket: dataSetA.ticket,
                priority: createProcessingPriority(),
                dataSets: [dataSetA, dataSetB] as Set<DataSet>,
        ).save(flush: true)
    }

    void "getNextWaitingImportId, when an instance is waiting, then return its id"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()

        when:
        Long id = scheduler.nextWaitingImportId

        then:
        1 * scheduler.dataSetImportInstanceService.waiting() >> importInstance
        id == importInstance.id
    }

    void "getNextWaitingImportId, when no instance is waiting, then return 0"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()

        when:
        Long id = scheduler.nextWaitingImportId

        then:
        1 * scheduler.dataSetImportInstanceService.waiting() >> null
        id == 0L
    }

    void "createWorkflowsTask, when all works, then create the runs of all data sets, run the decider with their artefacts and send the success mail"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()
        WorkflowRun runA = createWorkflowRun()
        WorkflowRun runB = createWorkflowRun()
        WorkflowArtefact artefactA = createWorkflowArtefact([producedBy: runA, artefactType: ArtefactType.DATA_SET])
        WorkflowArtefact artefactB = createWorkflowArtefact([producedBy: runB, artefactType: ArtefactType.DATA_SET])
        DeciderResult deciderResult = new DeciderResult()

        when:
        scheduler.createWorkflowsTask(importId)

        then:
        1 * scheduler.dataSetImportInstanceService.countInstancesInWaitingState() >> 1
        1 * scheduler.dataSetImportInitializationService.createWorkflowRuns([dataSetA, dataSetB], importInstance.priority) >> [runA, runB]
        0 * scheduler.dataSetImportInitializationService._
        1 * scheduler.allDecider.decide { it*.id.sort() == [artefactA.id, artefactB.id].sort() } >> deciderResult
        1 * scheduler.dataSetImportInstanceService.updateState(importId, WorkflowCreateState.SUCCESS)
        0 * scheduler.dataSetImportInstanceService._
        1 * scheduler.notificationCreator.sendDataSetImportWorkflowCreateSuccessMail(importInstance.ticket, importId, _, _, _)
    }

    void "createWorkflowsTask, when the decider throws an exception, then set the state to FAILED and send the error mail"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()
        OtpRuntimeException exception = new OtpRuntimeException("Decider throws exceptions")

        when:
        scheduler.createWorkflowsTask(importId)

        then:
        1 * scheduler.dataSetImportInstanceService.countInstancesInWaitingState() >> 1
        1 * scheduler.dataSetImportInitializationService.createWorkflowRuns(_, _) >> [createWorkflowRun(), createWorkflowRun()]
        1 * scheduler.allDecider.decide(_) >> { throw exception }
        1 * scheduler.dataSetImportInstanceService.updateState(importId, WorkflowCreateState.FAILED)
        0 * scheduler.dataSetImportInstanceService._
        1 * scheduler.notificationCreator.sendDataSetImportWorkflowCreateErrorMail(importInstance.ticket, importId, _, exception)
    }

    void "createWorkflowsTask, when the error mail fails, then the state is set to FAILED anyway and the mail exception is rethrown"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()
        OtpRuntimeException mailException = new OtpRuntimeException("Mail can not be created")
        OtpRuntimeException creationException = new OtpRuntimeException("Run creation fails")

        when:
        scheduler.createWorkflowsTask(importId)

        then:
        OtpRuntimeException thrown = thrown(OtpRuntimeException)
        thrown.is(mailException)
        1 * scheduler.dataSetImportInstanceService.countInstancesInWaitingState() >> 1
        1 * scheduler.dataSetImportInitializationService.createWorkflowRuns(_, _) >> { throw creationException }
        1 * scheduler.dataSetImportInstanceService.updateState(importId, WorkflowCreateState.FAILED)
        1 * scheduler.notificationCreator.sendDataSetImportWorkflowCreateErrorMail(_, _, _, _) >> { throw mailException }
    }

    void "createWorkflowsTask, when setting the state fails, then the error mail is sent anyway and the state exception is rethrown"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()
        OtpRuntimeException stateException = new OtpRuntimeException("State can not be saved")
        OtpRuntimeException creationException = new OtpRuntimeException("Run creation fails")

        when:
        scheduler.createWorkflowsTask(importId)

        then:
        OtpRuntimeException thrown = thrown(OtpRuntimeException)
        thrown.is(stateException)
        1 * scheduler.dataSetImportInstanceService.countInstancesInWaitingState() >> 1
        1 * scheduler.dataSetImportInitializationService.createWorkflowRuns(_, _) >> { throw creationException }
        1 * scheduler.dataSetImportInstanceService.updateState(importId, WorkflowCreateState.FAILED) >> { throw stateException }
        1 * scheduler.notificationCreator.sendDataSetImportWorkflowCreateErrorMail(_, _, _, _)
    }

    void "createWorkflowsTask, when the instance does not exist, then the error mail can not be created and the exception is rethrown"() {
        given:
        DataSetImportWorkflowCreatorScheduler scheduler = createWorkflowCreatorScheduler()
        long missingId = importId + 1000

        when:
        scheduler.createWorkflowsTask(missingId)

        then:
        thrown(FailedLoadingDbObjectException)
        2 * scheduler.messageSourceService.getMessage('workflow.dataSetImport.failedLoadingDataSetImportInstance', _) >> "message"
        0 * scheduler.notificationCreator._
    }

    @Override
    AbstractWorkflowCreatorScheduler createWorkflowCreatorScheduler() {
        DataSetImportWorkflowCreatorScheduler scheduler = new DataSetImportWorkflowCreatorScheduler(
                Mock(DataSetImportInstanceService),
                Mock(DataSetImportInitializationService),
        )
        scheduler.allDecider = Mock(AllDecider)
        scheduler.messageSourceService = Mock(MessageSourceService)
        scheduler.notificationCreator = Mock(NotificationCreator)
        scheduler.workflowSystemService = Mock(WorkflowSystemService)
        return scheduler
    }
}
