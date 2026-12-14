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

import grails.gorm.hibernate.annotation.ManagedEntity
import groovy.transform.ToString
import org.springframework.validation.Errors

import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.tracking.Ticket
import de.dkfz.tbi.otp.utils.Entity
import de.dkfz.tbi.otp.utils.validation.ImmutablePropertyValidator
import de.dkfz.tbi.otp.workflow.WorkflowCreateState
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

/**
 * A received import request of a {@link DataTypeVersion}, waiting to be registered as {@link DataSet}s.
 *
 * All properties except the {@link #state} are fixed after the creation, since the import request has to match the ticket, the data
 * type version, and the projects.
 */
@ManagedEntity
@ToString(includeNames = true, includePackage = false, excludes = ['rawJsonData'])
class RegisterDataSet implements Entity {

    Ticket ticket

    DataTypeVersion dataTypeVersion

    ProcessingPriority priority

    /** the projects referenced by the import request */
    Set<Project> projects

    /**
     * the import request as JSON, matching the request schema of the {@link #dataTypeVersion} and the number of the {@link #ticket}
     * ({@link RegisterDataSetValidator#validateRawJsonData})
     */
    String rawJsonData

    WorkflowCreateState state = WorkflowCreateState.WAITING

    static hasMany = [
            projects: Project,
    ]

    static Closure constraints = {
        ticket validator: ImmutablePropertyValidator.validator('ticket')
        dataTypeVersion validator: ImmutablePropertyValidator.validator('dataTypeVersion')
        priority validator: ImmutablePropertyValidator.validator('priority')
        projects nullable: false, minSize: 1, validator: ImmutablePropertyValidator.validator('projects')
        rawJsonData validator: { String val, RegisterDataSet obj, Errors errors ->
            // no rejected value: it would add the complete request to each error, of which there can be several for each row
            if (ImmutablePropertyValidator.isChanged(obj, 'rawJsonData')) {
                JsonValidationError.rejectAll(
                        [new JsonValidationError(ImmutablePropertyValidator.CHANGED, DataImportSchemaValidator.ROOT, null)],
                        errors,
                        'registerDataSet',
                        'rawJsonData',
                        null
                )
                return
            }
            JsonValidationError.rejectAll(
                    RegisterDataSetValidator.validateRawJsonData(val, obj.dataTypeVersion, obj.ticket),
                    errors,
                    'registerDataSet',
                    'rawJsonData',
                    null
            )
        }
    }

    /**
     * The changes of the fixed properties are rejected by the validation and, for the columns, also not written to the database.
     * Hibernate ignores "updatable: false" for the collection projects, therefore their changes are only rejected by the validation.
     */
    static Closure mapping = {
        rawJsonData type: 'text', updatable: false
        ticket index: 'register_data_set_ticket_idx', updatable: false
        dataTypeVersion index: 'register_data_set_data_type_version_idx', updatable: false
        priority index: 'register_data_set_priority_idx', updatable: false
        state index: 'register_data_set_state_idx'
    }
}
