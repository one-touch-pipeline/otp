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

import grails.gorm.transactions.Transactional
import groovy.util.logging.Slf4j
import org.springframework.transaction.TransactionStatus

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.workflow.shared.NoWorkflowVersionSpecifiedException
import de.dkfz.tbi.otp.workflowExecution.*

/**
 * Starts the import of a {@link DataSet} by creating a pending {@link WorkflowRun} of the {@link DataSetImportWorkflow}
 * with the data set as its output artefact. The {@link de.dkfz.tbi.otp.workflowExecution.WorkflowRunScheduler} then picks
 * the run up by itself.
 */
@Slf4j
@Transactional
class DataSetImportInitializationService {

    WorkflowArtefactService workflowArtefactService
    WorkflowRunService workflowRunService
    WorkflowService workflowService
    WorkflowVersionSelectorService workflowVersionSelectorService

    List<WorkflowRun> createWorkflowRuns(Collection<DataSet> dataSets, ProcessingPriority priority = null) {
        Workflow workflow = workflowService.getExactlyOneWorkflow(DataSetImportWorkflow.WORKFLOW)
        Map<Project, WorkflowVersion> versionByProject = [:]

        List<WorkflowRun> workflowRuns = dataSets.collect { DataSet dataSet ->
            WorkflowVersion version = versionByProject.computeIfAbsent(dataSet.project) { Project project ->
                findWorkflowVersion(project, workflow)
            }
            createWorkflowRun(dataSet, workflow, version, priority)
        }

        WorkflowRun.withTransaction { TransactionStatus status ->
            status.flush()
        }

        return workflowRuns
    }

    private WorkflowRun createWorkflowRun(DataSet dataSet, Workflow workflow, WorkflowVersion version, ProcessingPriority priority) {
        if (dataSet.workflowArtefact) {
            throw new IllegalArgumentException("DataSet ${dataSet.id} already has the import run ${dataSet.workflowArtefact.producedBy}, " +
                    "but a data set is imported exactly once")
        }

        Project project = dataSet.project

        // Unlike sequencing data, a data set has no pid that implies the project
        List<String> displayName = [
                "project: ${project.name}",
                "dataType: ${dataSet.dataTypeVersion.dataType.name}",
                "dataTypeVersion: ${dataSet.dataTypeVersion.dataTypeVersion}",
                "ticket: ${dataSet.ticket.ticketNumber}",
                "dataSet: ${dataSet.id}",
        ]*.toString()
        String shortName = "DataSetImport: ${project.name} ${dataSet.dataTypeVersion.dataType.name} ${dataSet.id}"

        // the version is passed, since the fragment job selects the configuration by it
        WorkflowRun run = workflowRunService.buildWorkflowRun(workflow, priority ?: project.processingPriority, "", project,
                displayName, shortName, version)
        WorkflowArtefact artefact = workflowArtefactService.buildWorkflowArtefact(new WorkflowArtefactValues(
                run, DataSetImportWorkflow.OUTPUT_DATASET_ROLE, ArtefactType.DATA_SET, displayName))

        dataSet.workflowArtefact = artefact
        dataSet.save(flush: false)

        log.debug("Created import run ${run} for DataSet ${dataSet.id}")
        return run
    }

    /**
     * There is deliberately no fallback to the newest version: which version imports the data of a project is a decision of the operator.
     */
    private WorkflowVersion findWorkflowVersion(Project project, Workflow workflow) {
        WorkflowVersion version = workflowVersionSelectorService.findByProjectSeqTypeWorkflow(project, null, workflow)?.workflowVersion
        if (!version) {
            throw new NoWorkflowVersionSpecifiedException("No version of the workflow '${workflow.name}' is selected for the project '${project.name}'")
        }
        return version
    }
}
