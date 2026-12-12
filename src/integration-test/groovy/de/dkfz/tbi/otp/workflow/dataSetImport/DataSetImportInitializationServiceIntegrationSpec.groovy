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

import grails.gorm.transactions.Rollback
import grails.testing.mixin.integration.Integration
import org.springframework.beans.factory.annotation.Autowired
import spock.lang.Specification

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.domainFactory.workflowSystem.DataSetImportWorkflowDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.utils.CollectionUtils
import de.dkfz.tbi.otp.workflow.shared.NoWorkflowVersionSpecifiedException
import de.dkfz.tbi.otp.workflowExecution.*

import java.time.LocalDate

/**
 * An integration test, since the version lookup is a criteria over nested associations and the run and the artefact are
 * saved as real rows. A unit test with mocked services would only check the mocks.
 */
@Rollback
@Integration
class DataSetImportInitializationServiceIntegrationSpec extends Specification implements DataSetImportWorkflowDomainFactory {

    @Autowired
    DataSetImportInitializationService service

    private Workflow workflow
    private WorkflowVersion version
    private DataSet dataSet

    void setupData() {
        workflow = findOrCreateDataSetImportWorkflow()
        version = createWorkflowVersion(apiVersion: createWorkflowApiVersion(workflow: workflow))
        dataSet = createDataSet()
    }

    void "createWorkflowRuns, when a version is selected, then create a pending run with the data set as output artefact"() {
        given:
        setupData()
        createSelector()

        when:
        WorkflowRun run = CollectionUtils.exactlyOneElement(service.createWorkflowRuns([dataSet]))

        then:
        run.workflow == workflow
        run.workflowVersion == version
        run.project == dataSet.project
        run.priority == dataSet.project.processingPriority
        run.state == WorkflowRun.State.PENDING
        run.shortDisplayName == "DataSetImport: ${dataSet.project.name} ${dataSet.dataTypeVersion.dataType.name} ${dataSet.id}"

        WorkflowArtefact artefact = dataSet.workflowArtefact
        artefact.outputRole == DataSetImportWorkflow.OUTPUT_DATASET_ROLE
        artefact.artefactType == ArtefactType.DATA_SET
        artefact.producedBy == run
        artefact.artefact.get() == dataSet
        artefact.displayName.contains("project: ${dataSet.project.name}")
        artefact.displayName.contains("dataSet: ${dataSet.id}")
    }

    void "createWorkflowRuns, when a priority is given, then it overrides the priority of the project"() {
        given:
        setupData()
        createSelector()
        ProcessingPriority priority = createProcessingPriority()

        when:
        WorkflowRun run = CollectionUtils.exactlyOneElement(service.createWorkflowRuns([dataSet], priority))

        then:
        run.priority == priority
        run.priority != dataSet.project.processingPriority
    }

    void "createWorkflowRuns, when no version is selected, then throw an exception naming the workflow and the project"() {
        given:
        setupData()

        when:
        service.createWorkflowRuns([dataSet])

        then:
        NoWorkflowVersionSpecifiedException e = thrown()
        e.message.contains("workflow '${workflow.name}'")
        e.message.contains("project '${dataSet.project.name}'")
        dataSet.workflowArtefact == null
    }

    void "createWorkflowRuns, when only a deprecated selector exists, then throw an exception naming the workflow and the project"() {
        given:
        setupData()
        createSelector(deprecationDate: LocalDate.now())

        when:
        service.createWorkflowRuns([dataSet])

        then:
        NoWorkflowVersionSpecifiedException e = thrown()
        e.message.contains("workflow '${workflow.name}'")
        e.message.contains("project '${dataSet.project.name}'")
        dataSet.workflowArtefact == null
    }

    void "createWorkflowRuns, when the data set already has an artefact, then throw an exception and create no second run"() {
        given:
        setupData()
        createSelector()
        dataSet.workflowArtefact = createWorkflowArtefact()
        dataSet.save(flush: true)
        int runCount = WorkflowRun.count()

        when:
        service.createWorkflowRuns([dataSet])

        then:
        IllegalArgumentException e = thrown()
        e.message.contains('imported exactly once')
        WorkflowRun.count() == runCount
    }

    void "createWorkflowRuns, when several data sets of two projects are given, then create one run per data set with the version of its project"() {
        given:
        setupData()
        createSelector()
        DataSet sameProjectDataSet = createDataSet(project: dataSet.project)
        Project otherProject = createProject()
        DataSet otherProjectDataSet = createDataSet(project: otherProject)
        WorkflowVersion otherVersion = createWorkflowVersion(apiVersion: version.apiVersion)
        createWorkflowVersionSelector(project: otherProject, seqType: null, workflowVersion: otherVersion)

        when:
        List<WorkflowRun> runs = service.createWorkflowRuns([dataSet, sameProjectDataSet, otherProjectDataSet])

        then:
        runs.size() == 3
        [dataSet, sameProjectDataSet, otherProjectDataSet].every { DataSet ds -> ds.workflowArtefact.artefact.get() == ds }
        runs*.workflowVersion == [version, version, otherVersion]
        runs*.project == [dataSet.project, dataSet.project, otherProject]
    }

    void "createWorkflowRuns, when the same data set is given twice, then throw an exception"() {
        given:
        setupData()
        createSelector()

        when:
        service.createWorkflowRuns([dataSet, dataSet])

        then:
        IllegalArgumentException e = thrown()
        e.message.contains('imported exactly once')
    }

    private WorkflowVersionSelector createSelector(Map properties = [:]) {
        return createWorkflowVersionSelector([
                project        : dataSet.project,
                seqType        : null,
                workflowVersion: version,
        ] + properties)
    }
}
