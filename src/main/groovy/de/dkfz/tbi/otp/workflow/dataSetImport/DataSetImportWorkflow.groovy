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

import org.springframework.stereotype.Component

import de.dkfz.tbi.otp.workflow.jobs.AttachUuidJob
import de.dkfz.tbi.otp.workflow.jobs.CalculateSizeJob
import de.dkfz.tbi.otp.workflow.jobs.Job
import de.dkfz.tbi.otp.workflow.jobs.SetCorrectPermissionJob
import de.dkfz.tbi.otp.workflow.jobs.WeskitCheckFragmentKeysJob
import de.dkfz.tbi.otp.workflowExecution.Artefact
import de.dkfz.tbi.otp.workflowExecution.LinearWorkflow

@Component
class DataSetImportWorkflow implements LinearWorkflow {

    public static final String WORKFLOW = "nf-copy-check"

    public static final String OUTPUT_DATASET_ROLE = "DATA_SET"

    @Override
    List<Class<? extends Job>> getJobList() {
        return [
                DataSetImportFragmentJob,
                WeskitCheckFragmentKeysJob,
                DataSetImportConditionalFailJob,
                AttachUuidJob,
                DataSetImportPrepareJob,
                DataSetImportExecuteWesPipelineJob,
                DataSetImportValidationJob,
                SetCorrectPermissionJob,
                CalculateSizeJob,
                DataSetImportFinishJob,
        ]
    }

    @Override
    Artefact createCopyOfArtefact(Artefact artefact) {
        return artefact
    }

    @Override
    void reconnectDependencies(Artefact artefact, Artefact newArtefact, String role) {
    }

    final String userDocumentation = null

    @Override
    boolean isAlignment() {
        return false
    }

    @Override
    boolean isAnalysis() {
        return false
    }
}
