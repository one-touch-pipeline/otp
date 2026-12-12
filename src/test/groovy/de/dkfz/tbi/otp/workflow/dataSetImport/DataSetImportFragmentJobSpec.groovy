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
import de.dkfz.tbi.otp.dataimport.DataType
import de.dkfz.tbi.otp.dataimport.DataTypeVersion
import de.dkfz.tbi.otp.dataimport.Key
import de.dkfz.tbi.otp.domainFactory.workflowSystem.DataSetImportWorkflowDomainFactory
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.workflow.ConcreteArtefactService
import de.dkfz.tbi.otp.workflowExecution.SingleSelectSelectorExtendedCriteria
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep

class DataSetImportFragmentJobSpec extends Specification implements DataTest, DataSetImportWorkflowDomainFactory {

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

    void "fetchSelectors, when called, then return only one criteria with workflow, version and project of the run"() {
        given:
        WorkflowStep workflowStep = createWorkflowStep([
                workflowRun: createWorkflowRun([
                        workflow: findOrCreateDataSetImportWorkflow(),
                ]),
        ])
        DataSet dataSet = createDataSet([project: workflowStep.workflowRun.project])

        DataSetImportFragmentJob job = new DataSetImportFragmentJob()
        job.concreteArtefactService = Mock(ConcreteArtefactService) {
            1 * getOutputArtefact(workflowStep, DataSetImportWorkflow.OUTPUT_DATASET_ROLE) >> dataSet
            0 * _
        }

        when:
        List<SingleSelectSelectorExtendedCriteria> criteriaList = job.fetchSelectors(workflowStep)

        then:
        criteriaList.size() == 1
        SingleSelectSelectorExtendedCriteria criteria = criteriaList.first()

        criteria.workflow == workflowStep.workflowRun.workflow
        criteria.workflowVersion == workflowStep.workflowRun.workflowVersion
        criteria.project == workflowStep.workflowRun.project
        criteria.seqType == null
        criteria.referenceGenome == null
        criteria.libraryPreparationKit == null
    }
}
