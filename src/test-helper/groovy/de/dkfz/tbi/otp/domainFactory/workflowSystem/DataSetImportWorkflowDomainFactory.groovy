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
package de.dkfz.tbi.otp.domainFactory.workflowSystem

import de.dkfz.tbi.otp.domainFactory.dataimport.DataImportDomainFactory
import de.dkfz.tbi.otp.workflow.dataSetImport.DataSetImportWorkflow
import de.dkfz.tbi.otp.workflowExecution.Workflow

/**
 * Combines the workflow system factories with the data import factories, so that a spec needs only this one trait.
 * Mixing in both {@link WorkflowSystemDomainFactory} and {@link DataImportDomainFactory} directly works as well, but IntelliJ
 * reports each method of the common {@link de.dkfz.tbi.otp.domainFactory.DomainFactoryCore} as a clash.
 */
trait DataSetImportWorkflowDomainFactory extends WorkflowSystemDomainFactory implements DataImportDomainFactory {

    Workflow findOrCreateDataSetImportWorkflow() {
        return findOrCreateWorkflow(DataSetImportWorkflow.WORKFLOW, [beanName: DataSetImportWorkflow.simpleName.uncapitalize()])
    }
}
