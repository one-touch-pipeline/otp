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
import org.springframework.beans.factory.annotation.Autowired
import spock.lang.Specification

import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

@Rollback
@Integration
class DataSetImportInstanceServiceIntegrationSpec extends Specification implements DataImportDomainFactory {

    @Autowired
    DataSetImportInstanceService dataSetImportInstanceService

    private ProcessingPriority defaultPriority

    // created in the test, not in setup, since only the test is rolled back
    private ProcessingPriority getDefaultPriority() {
        defaultPriority = defaultPriority ?: createProcessingPriority()
        return defaultPriority
    }

    private DataSetImportInstance createInstance(WorkflowCreateState state, Project... projects) {
        return createInstanceWithPriority(getDefaultPriority(), state, projects)
    }

    private DataSetImportInstance createInstanceWithPriority(ProcessingPriority priority, WorkflowCreateState state, Project... projects) {
        List<DataSet> dataSets = projects.collect { Project project -> createDataSet(project: project) }
        return new DataSetImportInstance(
                ticket: dataSets.first().ticket,
                priority: priority,
                dataSets: dataSets as Set<DataSet>,
                state: state,
        ).save(flush: true)
    }

    void "waiting, when several instances are waiting, then return the one with the lowest id"() {
        given:
        DataSetImportInstance first = createInstance(WorkflowCreateState.WAITING, createProject())
        createInstance(WorkflowCreateState.WAITING, createProject())

        expect:
        dataSetImportInstanceService.waiting().id == first.id
    }

    void "waiting, when instances with different priorities are waiting, then return the one with the highest priority, even with a higher id"() {
        given:
        createInstanceWithPriority(createProcessingPriority(priority: 100001), WorkflowCreateState.WAITING, createProject())
        DataSetImportInstance high = createInstanceWithPriority(createProcessingPriority(priority: 100100), WorkflowCreateState.WAITING, createProject())
        createInstanceWithPriority(createProcessingPriority(priority: 100010), WorkflowCreateState.WAITING, createProject())

        expect:
        dataSetImportInstanceService.waiting().id == high.id
    }

    void "waiting, when the instance with the highest priority shares a project with a processing one, then return the next by priority"() {
        given:
        Project shared = createProject()
        createInstance(WorkflowCreateState.PROCESSING, shared)
        createInstanceWithPriority(createProcessingPriority(priority: 100100), WorkflowCreateState.WAITING, shared)
        DataSetImportInstance next = createInstanceWithPriority(createProcessingPriority(priority: 100010), WorkflowCreateState.WAITING, createProject())

        expect:
        dataSetImportInstanceService.waiting().id == next.id
    }

    void "waiting, when no instance is waiting, then return null"() {
        given:
        createInstance(WorkflowCreateState.SUCCESS, createProject())
        createInstance(WorkflowCreateState.PROCESSING, createProject())
        createInstance(WorkflowCreateState.FAILED, createProject())

        expect:
        dataSetImportInstanceService.waiting() == null
    }

    void "waiting, when a waiting instance shares a project with an instance in state PROCESSING, then skip it"() {
        given:
        Project shared = createProject()
        createInstance(WorkflowCreateState.PROCESSING, shared, createProject())
        createInstance(WorkflowCreateState.WAITING, createProject(), shared)
        DataSetImportInstance free = createInstance(WorkflowCreateState.WAITING, createProject())

        expect:
        dataSetImportInstanceService.waiting().id == free.id
    }

    void "waiting, when the project is shared only with instances not in state PROCESSING, then do not skip it"() {
        given:
        Project shared = createProject()
        createInstance(WorkflowCreateState.SUCCESS, shared)
        createInstance(WorkflowCreateState.FAILED, shared)
        DataSetImportInstance waiting = createInstance(WorkflowCreateState.WAITING, shared)

        expect:
        dataSetImportInstanceService.waiting().id == waiting.id
    }

    void "waiting, when all waiting instances are blocked by a processing one, then return null"() {
        given:
        Project shared = createProject()
        createInstance(WorkflowCreateState.PROCESSING, shared)
        createInstance(WorkflowCreateState.WAITING, shared)

        expect:
        dataSetImportInstanceService.waiting() == null
    }

    void "countInstancesInWaitingState, when instances in different states exist, then count only the waiting ones"() {
        given:
        createInstance(WorkflowCreateState.WAITING, createProject())
        createInstance(WorkflowCreateState.WAITING, createProject())
        createInstance(WorkflowCreateState.PROCESSING, createProject())
        createInstance(WorkflowCreateState.SUCCESS, createProject())

        expect:
        dataSetImportInstanceService.countInstancesInWaitingState() == 2
    }

    void "updateState, when called, then the state of the instance is changed"() {
        given:
        DataSetImportInstance instance = createInstance(WorkflowCreateState.WAITING, createProject())

        when:
        dataSetImportInstanceService.updateState(instance.id, WorkflowCreateState.SUCCESS)

        then:
        DataSetImportInstance.get(instance.id).state == WorkflowCreateState.SUCCESS
    }

    void "changeProcessToWait, when called, then only the instances in state PROCESSING are set back to WAITING"() {
        given:
        DataSetImportInstance processing = createInstance(WorkflowCreateState.PROCESSING, createProject())
        DataSetImportInstance failed = createInstance(WorkflowCreateState.FAILED, createProject())
        DataSetImportInstance success = createInstance(WorkflowCreateState.SUCCESS, createProject())

        when:
        dataSetImportInstanceService.changeProcessToWait()

        then:
        DataSetImportInstance.get(processing.id).state == WorkflowCreateState.WAITING
        DataSetImportInstance.get(failed.id).state == WorkflowCreateState.FAILED
        DataSetImportInstance.get(success.id).state == WorkflowCreateState.SUCCESS
    }
}
