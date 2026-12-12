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
import de.dkfz.tbi.otp.utils.spreadsheet.Delimiter
import de.dkfz.tbi.otp.utils.spreadsheet.Row
import de.dkfz.tbi.otp.utils.spreadsheet.Spreadsheet
import de.dkfz.tbi.otp.workflow.jobs.AbstractWesValidationJob
import de.dkfz.tbi.otp.workflow.shared.ValidationJobFailedException
import de.dkfz.tbi.otp.workflowExecution.WorkflowStep

import java.nio.file.Files
import java.nio.file.Path

/**
 * Validates the copies of nf-copy-check. Besides the checks of the base class (WES runs succeeded, expected files and
 * directories exist and are readable), the report has to confirm each entry: a file can exist and still be a leftover
 * or a partial copy, and only the report says that nf-copy-check verified the checksum of that entry.
 */
@Component
@Slf4j
class DataSetImportValidationJob extends AbstractWesValidationJob implements DataSetImportShared {

    static final String REPORT_COLUMN_NAME = 'name'

    static final String REPORT_COLUMN_STATUS = 'status'

    static final String REPORT_STATUS_VERIFIED = 'verified'

    /**
     * nf-copy-check: the copy of a directory matches, but contains symbolic links pointing outside the directory, which still
     * point at the source. Such a copy is not self-contained, so the import does not accept it.
     */
    static final String REPORT_STATUS_VERIFIED_EXTERNAL_LINKS = 'verified-external-links'

    @Override
    protected List<Path> getExpectedFiles(WorkflowStep workflowStep) {
        DataSet dataSet = getDataSet(workflowStep)
        List<Path> files = getEntries(dataSet, KeyType.FILE).collectMany { DataSetEntryDto entry ->
            [dataSetWorkFileService.getPath(dataSet, entry), dataSetWorkFileService.getMd5sumPath(dataSet, entry)]
        }
        files.add(dataSetWorkFileService.getReportPath(dataSet))
        return files
    }

    @Override
    protected List<Path> getExpectedDirectories(WorkflowStep workflowStep) {
        DataSet dataSet = getDataSet(workflowStep)
        return getEntries(dataSet, KeyType.DIRECTORY).collect { DataSetEntryDto entry ->
            dataSetWorkFileService.getPath(dataSet, entry)
        }
    }

    /**
     * Every entry needs a row with status {@value #REPORT_STATUS_VERIFIED} in the report; all other entries are listed with their
     * reason. {@value #REPORT_STATUS_VERIFIED_EXTERNAL_LINKS} is rejected as well, since the import has to be self-contained.
     * The columns are found by their header, not by their position.
     */
    @Override
    protected void doFurtherValidation(WorkflowStep workflowStep) throws ValidationJobFailedException {
        DataSet dataSet = getDataSet(workflowStep)
        Path reportPath = dataSetWorkFileService.getReportPath(dataSet)
        Spreadsheet report = new Spreadsheet(Files.readString(reportPath), Delimiter.TAB)

        List<String> missingColumns = [REPORT_COLUMN_NAME, REPORT_COLUMN_STATUS].findAll { String column -> !report.getColumn(column) }
        if (missingColumns) {
            throw new ValidationJobFailedException("The report ${reportPath} has no column ${missingColumns.join(', ')}")
        }

        Map<String, String> statusByName = report.dataRows.collectEntries { Row row ->
            [(row.getCellByColumnTitle(REPORT_COLUMN_NAME).text): row.getCellByColumnTitle(REPORT_COLUMN_STATUS).text]
        }

        List<String> problems = dataSetService.getEntries(dataSet).findResults { DataSetEntryDto entry ->
            String reason = findUnverifiedReason(statusByName[entry.keyName])
            return reason ? "${entry.keyName}: ${reason}".toString() : null
        } as List<String>
        if (problems) {
            throw new ValidationJobFailedException("The report ${reportPath} does not confirm ${problems.size()} entries as " +
                    "${REPORT_STATUS_VERIFIED}:\n${problems.join('\n')}")
        }
        logService.addSimpleLogEntry(workflowStep, "The report confirms all entries as ${REPORT_STATUS_VERIFIED}")
    }

    /**
     * @return why an entry with the given status (null if it has no row) is not accepted, or null if it is verified
     */
    private static String findUnverifiedReason(String status) {
        switch (status) {
            case REPORT_STATUS_VERIFIED:
                return null
            case null:
                return "missing in the report"
            case REPORT_STATUS_VERIFIED_EXTERNAL_LINKS:
                return "the directory contains symbolic links pointing outside it (status ${REPORT_STATUS_VERIFIED_EXTERNAL_LINKS}), " +
                        "so the copy still depends on the source; replace these links by the data they point to and restart"
            default:
                return "has the unexpected status '${status}'"
        }
    }

    @Override
    protected void saveResult(WorkflowStep workflowStep) {
    }

    private List<DataSetEntryDto> getEntries(DataSet dataSet, KeyType keyType) {
        return dataSetService.getEntries(dataSet).findAll { DataSetEntryDto entry -> entry.keyType == keyType }
    }
}
