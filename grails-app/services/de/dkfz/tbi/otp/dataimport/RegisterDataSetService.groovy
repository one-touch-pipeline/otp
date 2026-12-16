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

import com.fasterxml.jackson.databind.JsonNode
import grails.gorm.transactions.Transactional

import de.dkfz.tbi.otp.administration.MailHelperService
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.tracking.TicketService
import de.dkfz.tbi.otp.utils.*
import de.dkfz.tbi.otp.workflow.WorkflowCreateState

import java.time.ZonedDateTime

/**
 * Registers the {@link RegisterDataSet}s accepted by the import API ({@link DataImportRequestService}) as {@link DataSet}s.
 * Triggered by the {@link RegisterDataSetScheduler}.
 */
@Transactional
class RegisterDataSetService {

    /** the age in days of a finished {@link RegisterDataSet}, after which it is deleted */
    static final int DELETE_OLD_DELAY_IN_DAYS = 28

    private static final String QUERY_NEXT_WAITING = """
        select registerDataSet
        from RegisterDataSet registerDataSet
        where registerDataSet.state = :waiting
        and not exists (
            select processingRegisterDataSet.id
            from RegisterDataSet processingRegisterDataSet
            where processingRegisterDataSet.state = :processing
            and exists (
                select processingProject.id
                from processingRegisterDataSet.projects processingProject
                where processingProject in (
                    select project
                    from registerDataSet.projects project
                )
            )
        )
        order by registerDataSet.priority.priority desc, registerDataSet.id asc
        """

    private static final String QUERY_COUNT_BY_STATE = """
        select count(registerDataSet)
        from RegisterDataSet registerDataSet
        where registerDataSet.state = :state
        """

    private static final String QUERY_OLD_FINISHED = """
        select registerDataSet
        from RegisterDataSet registerDataSet
        where registerDataSet.state in (:finishedStates)
        and registerDataSet.lastUpdated < :cutoff
        """

    MailHelperService mailHelperService
    MessageSourceService messageSourceService
    TicketService ticketService

    /**
     * Returns the waiting {@link RegisterDataSet} with the highest priority (then the lowest id), whose projects do not overlap with the
     * ones of a {@link RegisterDataSet} in state PROCESSING, or null if there is none.
     */
    RegisterDataSet nextWaitingRegisterDataSet() {
        return CollectionUtils.atMostOneElement(RegisterDataSet.executeQuery(
                QUERY_NEXT_WAITING,
                [
                        waiting   : WorkflowCreateState.WAITING,
                        processing: WorkflowCreateState.PROCESSING,
                ],
                [max: 1],
        ) as List<RegisterDataSet>)
    }

    int countProcessingRegisterDataSets() {
        return RegisterDataSet.executeQuery(QUERY_COUNT_BY_STATE, [state: WorkflowCreateState.PROCESSING])[0] as int
    }

    void updateState(long registerDataSetId, WorkflowCreateState state) {
        changeState(getRegisterDataSet(registerDataSetId), state)
    }

    /**
     * Recovers the entries stuck in PROCESSING by a restart; only meant to be called during startup.
     */
    void changeProcessToWait() {
        List<RegisterDataSet> processing = RegisterDataSet.executeQuery(
                "from RegisterDataSet rds where rds.state = :state", [state: WorkflowCreateState.PROCESSING]
        ) as List<RegisterDataSet>
        processing.each { RegisterDataSet registerDataSet ->
            changeState(registerDataSet, WorkflowCreateState.WAITING)
        }
    }

    /**
     * Saves one {@link DataSet} for each row of the import request, sets the state to SUCCESS and sends the mail about the success.
     * It is done in one transaction, so a failure does not leave a part of the rows registered.
     *
     * A {@link DataSetImportInstance} in state WAITING is saved for the registered {@link DataSet}s, which hands them over to the
     * creation of the workflow runs (otp-3140).
     */
    void registerDataSets(long registerDataSetId) {
        RegisterDataSet registerDataSet = getRegisterDataSet(registerDataSetId)
        DataTypeVersion dataTypeVersion = registerDataSet.dataTypeVersion

        Map<String, KeyType> keyTypes = DataImportSchemaValidator.extractKeyTypes(dataTypeVersion.rawJsonSchema)
        Set<String> projectKeys = keyTypes.findAll { String key, KeyType keyType -> keyType == KeyType.PROJECT }.keySet()
        List<JsonNode> rows = DataImportSchemaValidator.extractRows(registerDataSet.rawJsonData)
        Map<String, Project> projectsByName = registerDataSet.projects.collectEntries { Project project -> [(project.name): project] }

        List<DataSet> dataSets = []
        rows.eachWithIndex { JsonNode row, int index ->
            dataSets << saveDataSet(registerDataSet, row.toString(), projectOfRow(row, projectKeys, projectsByName, index))
        }
        new DataSetImportInstance(ticket: registerDataSet.ticket, priority: registerDataSet.priority, dataSets: dataSets as Set<DataSet>).save(flush: true)

        changeState(registerDataSet, WorkflowCreateState.SUCCESS)
        sendSuccessMail(registerDataSet, rows.size())
    }

    void sendRegisterErrorMail(long registerDataSetId, Throwable throwable) {
        RegisterDataSet registerDataSet = getRegisterDataSet(registerDataSetId)

        Map<String, Object> properties = mailProperties(registerDataSet)
        properties.stackTrace = StackTraceUtils.getStackTrace(throwable)
        properties.retryCommand = ("ctx.registerDataSetService.updateState(${registerDataSetId}L, " +
                "de.dkfz.tbi.otp.workflow.WorkflowCreateState.WAITING)").toString()
        String subject = messageSourceService.createMessage('dataImport.register.error.subject', properties)
        String body = messageSourceService.createMessage('dataImport.register.error.body', properties)
        mailHelperService.saveErrorMailInNewTransaction(subject, body)
    }

    /**
     * Deletes the {@link RegisterDataSet}s in state SUCCESS or FAILED, which were not changed for the given number of days.
     */
    void deleteOldRegisterDataSets(int delayInDays) {
        Date cutoff = Date.from(ZonedDateTime.now().minusDays(delayInDays).toInstant())
        List<RegisterDataSet> registerDataSets = RegisterDataSet.executeQuery(
                QUERY_OLD_FINISHED,
                [
                        finishedStates: [WorkflowCreateState.SUCCESS, WorkflowCreateState.FAILED],
                        cutoff        : cutoff,
                ],
        ) as List<RegisterDataSet>
        registerDataSets.each { RegisterDataSet registerDataSet ->
            log.info("Delete ${registerDataSet.state} RegisterDataSet ${registerDataSet.id} of ticket ${registerDataSet.ticket.ticketNumber}")
            registerDataSet.delete(flush: true)
        }
    }

    // validate: false, since only the state changes, and a validation would check the complete import request again
    private void changeState(RegisterDataSet registerDataSet, WorkflowCreateState state) {
        registerDataSet.state = state
        registerDataSet.save(validate: false, flush: true)
        log.info("Change RegisterDataSet ${registerDataSet.id} to ${state}")
    }

    // no flush, which would be done for every row; the data sets are written by the flush when saving the DataSetImportInstance
    private static DataSet saveDataSet(RegisterDataSet registerDataSet, String row, Project project) {
        return new DataSet(
                ticket: registerDataSet.ticket,
                project: project,
                dataTypeVersion: registerDataSet.dataTypeVersion,
                rawJsonData: row,
        ).save(flush: false)
    }

    private static Project projectOfRow(JsonNode row, Set<String> projectKeys, Map<String, Project> projectsByName, int rowIndex) {
        List<String> projectNames = projectKeys.collect { String key -> row.path(key) }.findAll { JsonNode value -> value.isTextual() }*.asText()
        if (projectNames.size() != 1) {
            throw new IllegalStateException("Row ${rowIndex} needs exactly one value of the key type ${KeyType.PROJECT}, " +
                    "but has ${projectNames.size()}")
        }
        Project project = projectsByName[projectNames.first()]
        if (!project) {
            throw new IllegalStateException("Row ${rowIndex} references the project '${projectNames.first()}', " +
                    "which is not one of the projects of the import request")
        }
        return project
    }

    private void sendSuccessMail(RegisterDataSet registerDataSet, int dataSetCount) {
        Map<String, Object> properties = mailProperties(registerDataSet)
        properties.dataSetCount = dataSetCount
        String subject = messageSourceService.createMessage('dataImport.register.success.subject', properties)
        String body = messageSourceService.createMessage('dataImport.register.success.body', properties)
        mailHelperService.saveMail(subject, body)
    }

    private Map<String, Object> mailProperties(RegisterDataSet registerDataSet) {
        Ticket ticket = registerDataSet.ticket
        return [
                prefixedTicketNumber: ticketService.getPrefixedTicketNumber(ticket),
                ticketNumber        : ticket.ticketNumber,
                dataTypeName        : registerDataSet.dataTypeVersion.dataType.name,
                version             : registerDataSet.dataTypeVersion.dataTypeVersion,
                projects            : registerDataSet.projects*.name.sort().join(', '),
                registerDataSetId   : registerDataSet.id,
        ]
    }

    private static RegisterDataSet getRegisterDataSet(long registerDataSetId) {
        RegisterDataSet registerDataSet = RegisterDataSet.get(registerDataSetId)
        if (!registerDataSet) {
            throw new IllegalArgumentException("RegisterDataSet ${registerDataSetId} does not exist")
        }
        return registerDataSet
    }
}
