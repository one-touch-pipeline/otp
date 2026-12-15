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
import org.springframework.context.MessageSource
import org.springframework.security.access.prepost.PreAuthorize

import de.dkfz.tbi.otp.administration.MailHelperService
import de.dkfz.tbi.otp.infrastructure.FileService
import de.dkfz.tbi.otp.job.processing.FileSystemService
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.tracking.TicketService
import de.dkfz.tbi.otp.utils.MessageSourceService
import de.dkfz.tbi.otp.utils.Result
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

import java.nio.file.FileSystem
import java.nio.file.Files
import java.nio.file.Path

/**
 * Validates incoming arbitrary data import requests and, when valid, queues them as {@link RegisterDataSet}s.
 */
@Transactional
class DataImportRequestService {

    static final String UNKNOWN_DATA_TYPE = "${DataImportSchemaValidator.CODE_PREFIX}unknown.data.type"
    static final String UNKNOWN_DATA_TYPE_VERSION = "${DataImportSchemaValidator.CODE_PREFIX}unknown.data.type.version"
    static final String UNKNOWN_PROJECT = "${DataImportSchemaValidator.CODE_PREFIX}unknown.project"
    static final String PROJECT_NOT_OPEN = "${DataImportSchemaValidator.CODE_PREFIX}project.not.open"
    static final String PATH_NOT_FOUND = "${DataImportSchemaValidator.CODE_PREFIX}path.not.found"
    static final String PATH_NOT_A_FILE = "${DataImportSchemaValidator.CODE_PREFIX}path.not.a.file"
    static final String PATH_NOT_A_DIRECTORY = "${DataImportSchemaValidator.CODE_PREFIX}path.not.a.directory"
    static final String PATH_NOT_READABLE = "${DataImportSchemaValidator.CODE_PREFIX}path.not.readable"

    private static final String MESSAGE_PREFIX = 'registerDataSet.rawJsonData.'
    private static final Set<KeyType> PATH_KEY_TYPES = EnumSet.of(KeyType.FILE, KeyType.DIRECTORY)

    FileSystemService fileSystemService
    FileService fileService
    TicketService ticketService
    MailHelperService mailHelperService
    MessageSource messageSource
    MessageSourceService messageSourceService

    /**
     * Validates an import request JSON against the envelope schema, the registered {@link DataTypeVersion} schema,
     * known OTP projects, and filesystem existence/readability of all FILE and DIRECTORY paths.
     *
     * Accepted requests create (or reuse) a {@link Ticket}, persist a {@link RegisterDataSet} in state
     * {@link WorkflowCreateState#WAITING}, and queue a notification email to the ticket system.
     */
    @PreAuthorize("hasRole('ROLE_API_CLIENT')")
    DataImportRequestResult submitImportRequest(String rawJson) {
        // stage 1: each step needs the result of the one before, so the first failure is returned
        Result<ImportRequest, List<JsonValidationError>> parsed = DataImportSchemaValidator.parseRequestEnvelope(rawJson)
        if (parsed.failure) {
            return reject(parsed.error)
        }
        ImportRequest request = parsed.value

        Result<DataTypeVersion, List<JsonValidationError>> resolved = resolveDataTypeVersion(request)
        if (resolved.failure) {
            return reject(resolved.error)
        }
        DataTypeVersion dataTypeVersion = resolved.value

        List<JsonValidationError> schemaErrors = DataImportSchemaValidator.validateImportRequest(request, dataTypeVersion)
        if (schemaErrors) {
            return reject(schemaErrors)
        }

        // stage 2: the checks are independent of each other, so all their errors are returned together
        Map<String, KeyType> keyTypes = DataImportSchemaValidator.extractKeyTypes(dataTypeVersion.rawJsonSchema)
        List<RowValue> projectValues = DataImportSchemaValidator.extractRowValues(request, keyTypes, EnumSet.of(KeyType.PROJECT))
        List<RowValue> pathValues = DataImportSchemaValidator.extractRowValues(request, keyTypes, PATH_KEY_TYPES)

        Map<String, Project> projectsByName = findProjectsByName(projectValues)
        List<JsonValidationError> semanticErrors = invalidProjects(projectValues, projectsByName) + invalidPaths(pathValues)
        if (semanticErrors) {
            return reject(semanticErrors)
        }

        // stage 3: queue the request
        Set<Project> projects = new LinkedHashSet<Project>(projectValues.collect { RowValue rv -> projectsByName[rv.value] })
        return toAccepted(queue(request, dataTypeVersion, projects))
    }

    private Result<DataTypeVersion, List<JsonValidationError>> resolveDataTypeVersion(ImportRequest request) {
        DataType dataType = findDataType(request.dataType)
        if (!dataType) {
            return Result.failure([new JsonValidationError(
                    UNKNOWN_DATA_TYPE,
                    DataImportSchemaValidator.location(DataImportSchemaValidator.DATA_TYPE),
                    request.dataType,
            )])
        }
        DataTypeVersion dataTypeVersion = findDataTypeVersion(dataType, request.version)
        if (!dataTypeVersion) {
            return Result.failure([new JsonValidationError(
                    UNKNOWN_DATA_TYPE_VERSION,
                    DataImportSchemaValidator.location(DataImportSchemaValidator.VERSION),
                    "${request.dataType} version ${request.version}".toString(),
            )])
        }
        return Result.success(dataTypeVersion)
    }

    private Map<String, Project> findProjectsByName(List<RowValue> projectValues) {
        List<String> uniqueNames = projectValues*.value.unique()
        if (!uniqueNames) {
            return [:]
        }
        return findProjectsByNames(uniqueNames).collectEntries { Project p -> [(p.name): p] } as Map<String, Project>
    }

    /**
     * @return an error for each unknown project, and for each project which is not open, since, like for the metadata import,
     * no data can be imported into a closed, archived or deleted project
     */
    private List<JsonValidationError> invalidProjects(List<RowValue> projectValues, Map<String, Project> projectsByName) {
        return projectValues.collect { RowValue rv ->
            Project project = projectsByName[rv.value]
            if (!project) {
                return new JsonValidationError(UNKNOWN_PROJECT, rv.location, rv.value)
            }
            if (project.state != Project.State.OPEN) {
                return new JsonValidationError(PROJECT_NOT_OPEN, rv.location, "\"${project.name}\" is ${project.state.name().toLowerCase()}".toString())
            }
            return null
        }.findAll()
    }

    private List<JsonValidationError> invalidPaths(List<RowValue> pathValues) {
        if (!pathValues) {
            return []
        }
        FileSystem fileSystem = fileSystemService.remoteFileSystem
        Map<String, String> cachedErrors = [:]
        List<JsonValidationError> errors = []
        pathValues.each { RowValue rv ->
            String cacheKey = "${rv.keyType.name()}:${rv.value}"
            String errorCode = cachedErrors.containsKey(cacheKey) ? cachedErrors[cacheKey] : checkPath(fileSystem.getPath(rv.value), rv.keyType)
            cachedErrors[cacheKey] = errorCode
            if (errorCode) {
                errors << new JsonValidationError(errorCode, rv.location, rv.value)
            }
        }
        return errors
    }

    private RegisterDataSet queue(ImportRequest request, DataTypeVersion dataTypeVersion, Set<Project> projects) {
        Ticket ticket = findOrCreateTicket(request.ticketNumber.toString())
        ProcessingPriority highestPriority = projects*.processingPriority.max { ProcessingPriority p -> p.priority }
        RegisterDataSet registerDataSet = saveRegisterDataSet(ticket, dataTypeVersion, highestPriority, projects, request.rawJson)
        sendQueuedMail(registerDataSet, request.rowCount)
        return registerDataSet
    }

    private static DataImportRequestResult toAccepted(RegisterDataSet registerDataSet) {
        return DataImportRequestResult.accept(new DataImportRequestResult.Accepted(
                registerDataSet.ticket.ticketNumber,
                registerDataSet.id,
                registerDataSet.dataTypeVersion.dataType.name,
                registerDataSet.dataTypeVersion.dataTypeVersion,
                registerDataSet.projects*.name.sort(),
        ))
    }

    private String checkPath(Path path, KeyType keyType) {
        if (!Files.exists(path)) {
            return PATH_NOT_FOUND
        }
        if (keyType == KeyType.FILE && !Files.isRegularFile(path)) {
            return PATH_NOT_A_FILE
        }
        if (keyType == KeyType.DIRECTORY && !Files.isDirectory(path)) {
            return PATH_NOT_A_DIRECTORY
        }
        if (!fileService.fileIsReadable(path)) {
            return PATH_NOT_READABLE
        }
        return null
    }

    private void sendQueuedMail(RegisterDataSet registerDataSet, int rowCount) {
        Map<String, Object> properties = [
                prefixedTicketNumber: ticketService.getPrefixedTicketNumber(registerDataSet.ticket),
                ticketNumber        : registerDataSet.ticket.ticketNumber,
                dataTypeName        : registerDataSet.dataTypeVersion.dataType.name,
                version             : registerDataSet.dataTypeVersion.dataTypeVersion,
                projects            : registerDataSet.projects*.name.sort().join(', '),
                rowCount            : rowCount,
                registerDataSetId   : registerDataSet.id,
        ]
        String subject = messageSourceService.createMessage('dataImport.request.queued.subject', properties)
        String body = messageSourceService.createMessage('dataImport.request.queued.body', properties)

        mailHelperService.saveMail(subject, body)
    }

    private DataImportRequestResult reject(List<JsonValidationError> errors) {
        List<DataImportRequestResult.ErrorDetail> details = errors.collect { JsonValidationError error ->
            String defaultMessage = "${error.code} at ${error.location}${error.detail ? ": ${error.detail}" : ''}"
            String message = messageSource.getMessage(
                    "${MESSAGE_PREFIX}${error.code}",
                    [error.location, error.detail] as Object[],
                    defaultMessage,
                    Locale.ENGLISH,
            )
            new DataImportRequestResult.ErrorDetail(error.code, error.location, message)
        }
        return DataImportRequestResult.reject(details)
    }

    private DataType findDataType(String dataTypeName) {
        return DataType.where { name == dataTypeName }.get()
    }

    private DataTypeVersion findDataTypeVersion(DataType requestedDataType, int requestedVersion) {
        return DataTypeVersion.where { dataType == requestedDataType && dataTypeVersion == requestedVersion }.get()
    }

    private List<Project> findProjectsByNames(List<String> projectNames) {
        return Project.where { name in projectNames }.list()
    }

    private Ticket findOrCreateTicket(String number) {
        return Ticket.where { ticketNumber == number }.get() ?: ticketService.createTicket(number, null, true)
    }

    private RegisterDataSet saveRegisterDataSet(
            Ticket ticket,
            DataTypeVersion dataTypeVersion,
            ProcessingPriority priority,
            Set<Project> projects,
            String rawJson
    ) {
        RegisterDataSet registerDataSet = new RegisterDataSet(
                ticket: ticket,
                dataTypeVersion: dataTypeVersion,
                priority: priority,
                projects: projects,
                rawJsonData: rawJson,
                state: WorkflowCreateState.WAITING,
        )
        return registerDataSet.save(flush: true)
    }
}
