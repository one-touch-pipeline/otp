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

import groovy.util.logging.Slf4j
import org.springframework.stereotype.Component

import de.dkfz.tbi.otp.dataimport.DataSet
import de.dkfz.tbi.otp.dataimport.DataSetEntryDto
import de.dkfz.tbi.otp.workflow.jobs.AbstractExecuteWesPipelineJob
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep
import de.dkfz.tbi.otp.workflowExecution.wes.WesWorkflowType

import java.nio.file.Path

/**
 * Triggers one nf-copy-check run on WESkit, which copies all sources of the data set into the work folder and verifies the copies.
 */
@Component
@Slf4j
class DataSetImportExecuteWesPipelineJob extends AbstractExecuteWesPipelineJob implements DataSetImportShared {

    @Override
    WesWorkflowType getWorkflowType() {
        return WesWorkflowType.NEXTFLOW
    }

    /**
     * One WES call with one nf-copy-check entry per source:
     * <ul>
     *     <li>destination: relative to the work folder, taken from {@link de.dkfz.tbi.otp.dataimport.DataSetWorkFileService},
     *         which the validation job uses, too, so that writing and checking cannot drift apart</li>
     *     <li>name: the key name, since nf-copy-check needs a unique name per entry and key names are unique per data type</li>
     *     <li>md5: only if known. nf-copy-check documents the key as optional and computes the checksum otherwise</li>
     * </ul>
     * overwriteExisting is not set: its default false is right, since the work folder has just been emptied.
     */
    // false positives for UnsafeImplementationAsMap & UnnecessaryCast
    @SuppressWarnings(["UnsafeImplementationAsMap", "UnnecessaryCast"])
    @Override
    Map<Path, Map<String, Object>> getRunSpecificParameters(WorkflowStep workflowStep, Path basePath) {
        DataSet dataSet = getDataSet(workflowStep)
        return [
                (basePath): [
                        outputDir: basePath.toString(),
                        copies   : dataSetService.getEntries(dataSet).collect { DataSetEntryDto entry ->
                            Map<String, String> copy = [
                                    source     : entry.source,
                                    destination: basePath.relativize(dataSetWorkFileService.getPath(dataSet, entry)).toString(),
                                    name       : entry.keyName,
                            ]
                            if (entry.md5sum) {
                                copy.md5 = entry.md5sum
                            }
                            return copy
                        },
                ],
        ] as Map<Path, Map<String, Object>>
    }

    /**
     * Nothing can be reused, unlike the existing reports of FastQC, so the copy is always triggered.
     */
    @Override
    boolean shouldWeskitJobSend(WorkflowStep workflowStep) {
        return true
    }
}
