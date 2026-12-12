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
import spock.lang.Specification

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.workflow.ConcreteArtefactService
import de.dkfz.tbi.otp.workflowExecution.Workflow
import de.dkfz.tbi.otp.workflowExecution.WorkflowRun
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep

class DataSetImportSharedSpec extends Specification implements DataTest {

    @Override
    Class[] getDomainClassesToMock() {
        return [
                DataSet,
                Workflow,
                WorkflowRun,
                WorkflowStep,
        ]
    }

    void "getDataSet, when the step belongs to the dataSet import workflow, then return the output artefact of the dataSet role"() {
        given:
        DataSetImportSharedInstance dataSetImportShared = new DataSetImportSharedInstance()
        WorkflowStep workflowStep = createWorkflowStep(DataSetImportWorkflow.WORKFLOW)
        DataSet dataSet = new DataSet()
        dataSetImportShared.concreteArtefactService = Mock(ConcreteArtefactService) {
            1 * getOutputArtefact(workflowStep, DataSetImportWorkflow.OUTPUT_DATASET_ROLE) >> dataSet
            0 * _
        }

        expect:
        dataSetImportShared.getDataSet(workflowStep) == dataSet
    }

    void "getDataSet, when the step belongs to another workflow, then throw an AssertionError"() {
        given:
        DataSetImportSharedInstance dataSetImportShared = new DataSetImportSharedInstance()
        WorkflowStep workflowStep = createWorkflowStep('other workflow')
        dataSetImportShared.concreteArtefactService = Mock(ConcreteArtefactService) {
            0 * _
        }

        when:
        dataSetImportShared.getDataSet(workflowStep)

        then:
        AssertionError e = thrown()
        e.message.contains('other workflow')
    }

    private static WorkflowStep createWorkflowStep(String workflowName) {
        return new WorkflowStep(workflowRun: new WorkflowRun(workflow: new Workflow(name: workflowName)))
    }

    @SuppressWarnings('EmptyClass')
    class DataSetImportSharedInstance implements DataSetImportShared {}
}
