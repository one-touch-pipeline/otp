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

import grails.gorm.transactions.Transactional

import de.dkfz.tbi.otp.filestore.FilestoreService
import de.dkfz.tbi.otp.filestore.WorkFolderNotAttachedException
import de.dkfz.tbi.otp.utils.validation.OtpPathValidator
import de.dkfz.tbi.otp.workflowExecution.WorkflowRun

import java.nio.file.Path

/**
 * Paths of an imported {@link DataSet} in the work folder of the {@link de.dkfz.tbi.otp.workflowExecution.WorkflowRun} producing it:
 * <pre>
 * &lt;work folder&gt;/&lt;keyName&gt;/&lt;name of the source&gt;
 * &lt;work folder&gt;/&lt;keyName&gt;/&lt;name of the source&gt;.md5   (only for FILE entries)
 * &lt;work folder&gt;/{@value #REPORT_FILE_NAME}
 * </pre>
 *
 * All methods throw an {@link IllegalStateException} if the data set has no producing run,
 * and a {@link WorkFolderNotAttachedException} if the producing run has no work folder yet.
 */
@Transactional(readOnly = true)
class DataSetWorkFileService implements DataSetFileService {

    /** the report of the copy check, written into the work folder and read by the validation job */
    static final String REPORT_FILE_NAME = "copy-check-report.tsv"

    static final String MD5SUM_FILE_SUFFIX = ".md5"

    FilestoreService filestoreService

    @Override
    Path getDirectoryPath(DataSet dataSet, DataSetEntryDto entry) {
        String folderName = checkedFolderName(entry)
        return getBasePath(dataSet).resolve(folderName)
    }

    @Override
    Path getPath(DataSet dataSet, DataSetEntryDto entry) {
        return getDirectoryPath(dataSet, entry).resolve(getSourceName(entry))
    }

    Path getMd5sumPath(DataSet dataSet, DataSetEntryDto entry) {
        if (entry.keyType != KeyType.FILE) {
            throw new IllegalArgumentException("Only entries of type ${KeyType.FILE} have an md5sum file, but '${entry.keyName}' is of type ${entry.keyType}")
        }
        return getPath(dataSet, entry).resolveSibling(getSourceName(entry) + MD5SUM_FILE_SUFFIX)
    }

    Path getReportPath(DataSet dataSet) {
        return getBasePath(dataSet).resolve(REPORT_FILE_NAME)
    }

    /**
     * The key name is the folder name. {@link DataTypeVersionValidator} ensures valid names for new data type versions; this
     * check keeps a path outside the work folder impossible, also for data type versions saved before that rule.
     */
    private static String checkedFolderName(DataSetEntryDto entry) {
        if (!(entry.keyType in [KeyType.FILE, KeyType.DIRECTORY])) {
            throw new IllegalArgumentException("Only entries of type ${KeyType.FILE} or ${KeyType.DIRECTORY} are copied, " +
                    "but '${entry.keyName}' is of type ${entry.keyType}")
        }
        if (!OtpPathValidator.isValidPathComponent(entry.keyName)) {
            throw new IllegalArgumentException("The key name '${entry.keyName}' is not a valid folder name")
        }
        return entry.keyName
    }

    private Path getBasePath(DataSet dataSet) {
        WorkflowRun run = dataSet.workflowArtefact?.producedBy
        if (!run) {
            throw new IllegalStateException("DataSet ${dataSet.id} is not produced by a WorkflowRun, so it has no work folder")
        }
        return filestoreService.getWorkFolderPath(run)
    }

    /**
     * The last component of the source path. A plain string operation suffices, since the validation of the data set
     * ({@link DataSetValidator}) guarantees an absolute path with "/" as separator, at least one component, no trailing "/",
     * and no "." or ".." components.
     */
    private static String getSourceName(DataSetEntryDto entry) {
        return entry.source.substring(entry.source.lastIndexOf('/') + 1)
    }
}
