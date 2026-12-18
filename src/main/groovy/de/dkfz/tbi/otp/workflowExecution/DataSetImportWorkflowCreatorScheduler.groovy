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

import groovy.util.logging.Slf4j
import org.springframework.stereotype.Component

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.dataimport.DataSetImportInstance
import de.dkfz.tbi.otp.dataimport.DataSetImportInstanceService
import de.dkfz.tbi.otp.utils.LogUsedTimeUtils
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportInitializationService
import de.dkfz.tbi.otp.workflow.shared.FailedLoadingDbObjectException
import de.dkfz.tbi.otp.workflowExecution.decider.DeciderResult

import java.time.Instant

/**
 * Creates the workflow runs of the data sets registered by the RegisterDataSetScheduler, and runs the deciders afterwards.
 */
@Slf4j
@Component
class DataSetImportWorkflowCreatorScheduler extends AbstractWorkflowCreatorScheduler {

    private final DataSetImportInstanceService dataSetImportInstanceService

    private final DataSetImportInitializationService dataSetImportInitializationService

    DataSetImportWorkflowCreatorScheduler(
            DataSetImportInstanceService dataSetImportInstanceService,
            DataSetImportInitializationService dataSetImportInitializationService
    ) {
        this.dataSetImportInstanceService = dataSetImportInstanceService
        this.dataSetImportInitializationService = dataSetImportInitializationService
    }

    @Override
    Long getNextWaitingImportId() {
        DataSetImportInstance importInstance = dataSetImportInstanceService.waiting()
        return importInstance ? importInstance.id : 0L
    }

    @Override
    void updateImportState(Long id, WorkflowCreateState state) {
        dataSetImportInstanceService.updateState(id, state)
    }

    @Override
    protected String getImportIdentifier(Long importId) {
        return "DataSetImport [ID: ${importId}]"
    }

    @Override
    protected DeciderResult createWorkflows(Long importId) {
        DataSetImportInstance importInstanceDb = getImportInstance(importId)
        int count = importInstanceDb.dataSets.size()

        return LogUsedTimeUtils.logUsedTimeStartEnd(log, "create workflows for ${importInstanceDb} " +
                "(dataSets: ${count}, ${dataSetImportInstanceService.countInstancesInWaitingState()} in queue)") {
            // runs in the transaction of the base class, therefore either the runs of all data sets are created or none
            List<WorkflowRun> runs = dataSetImportInitializationService.createWorkflowRuns(
                    importInstanceDb.dataSets.sort { DataSet dataSet -> dataSet.id }, importInstanceDb.priority)

            Collection<WorkflowArtefact> workflowArtefacts = runs.collectMany { it.outputArtefacts*.value }
            DeciderResult deciderResult = allDecider.decide(workflowArtefacts)

            dataSetImportInstanceService.updateState(importId, WorkflowCreateState.SUCCESS)

            return deciderResult
        }
    }

    @Override
    protected void createSuccessMail(Long importId, Instant instant, String message, Map<String, String> attachments) {
        notificationCreator.sendDataSetImportWorkflowCreateSuccessMail(getImportInstance(importId).ticket, importId, instant, message, attachments)
    }

    @Override
    protected void createErrorMail(Long importId, Instant instant, Throwable throwable) {
        notificationCreator.sendDataSetImportWorkflowCreateErrorMail(getImportInstance(importId).ticket, importId, instant, throwable)
    }

    @Override
    protected Instant getExecutionTimestamp(Long importId) {
        DataSetImportInstance importInstanceDb = DataSetImportInstance.get(importId)
        return importInstanceDb ? importInstanceDb.dateCreated.toInstant() : null
    }

    private DataSetImportInstance getImportInstance(Long importId) {
        DataSetImportInstance importInstanceDb = DataSetImportInstance.get(importId)
        if (!importInstanceDb) {
            String message = messageSourceService.getMessage("workflow.dataSetImport.failedLoadingDataSetImportInstance", [importId.toString()].toArray())
            log.error(message)
            throw new FailedLoadingDbObjectException(message)
        }
        return importInstanceDb
    }
}
