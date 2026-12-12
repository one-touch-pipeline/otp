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
import de.dkfz.tbi.otp.dataimport.KeyType
import de.dkfz.tbi.otp.infrastructure.FileService
import de.dkfz.tbi.otp.job.processing.FileSystemService
import de.dkfz.tbi.otp.workflow.jobs.AbstractConditionalFailJob
import de.dkfz.tbi.otp.workflow.shared.WorkflowException
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep

import java.nio.file.FileSystem
import java.nio.file.Files
import java.nio.file.Path

/**
 * Fails the run early if a source of the data set cannot be copied, listing all problems at once,
 * so that the operator can fix every path before restarting.
 */
@Component
@Slf4j
class DataSetImportConditionalFailJob extends AbstractConditionalFailJob implements DataSetImportShared {

    FileService fileService

    FileSystemService fileSystemService

    DataSetImportConditionalFailJob(FileService fileService, FileSystemService fileSystemService) {
        this.fileService = fileService
        this.fileSystemService = fileSystemService
    }

    @Override
    protected void check(WorkflowStep workflowStep) {
        DataSet dataSet = getDataSet(workflowStep)
        List<DataSetEntryDto> entries = dataSetService.getEntries(dataSet)
        if (!entries) {
            throw new WorkflowException("DataSet ${dataSet.id} has nothing to copy")
        }

        FileSystem fileSystem = fileSystemService.remoteFileSystem
        List<String> problems = entries.findResults { DataSetEntryDto entry ->
            findProblem(entry, fileSystem.getPath(entry.source))
        } as List<String>
        if (problems) {
            throw new WorkflowException("The following ${problems.size()} sources of DataSet ${dataSet.id} cannot be copied:\n${problems.join('\n')}")
        }
    }

    private String findProblem(DataSetEntryDto entry, Path source) {
        String problem = checkSource(entry, source)
        return problem ? "${entry.keyName}: ${source} ${problem}" : null
    }

    private String checkSource(DataSetEntryDto entry, Path source) {
        if (!Files.exists(source)) {
            return "does not exist"
        }
        switch (entry.keyType) {
            case KeyType.FILE:
                if (!Files.isRegularFile(source)) {
                    return "is not a file"
                }
                if (!fileService.fileIsReadable(source)) {
                    return "is not readable"
                }
                return Files.size(source) == 0L ? "has no content" : null
            case KeyType.DIRECTORY:
                // nf-copy-check rejects a symbolic link as directory, so fail here with a clear message
                if (Files.isSymbolicLink(source)) {
                    return "is a symbolic link"
                }
                if (!Files.isDirectory(source)) {
                    return "is not a directory"
                }
                return fileService.fileIsReadable(source) ? null : "is not readable"
            default:
                throw new IllegalArgumentException("Unexpected key type ${entry.keyType} of entry '${entry.keyName}'")
        }
    }
}
