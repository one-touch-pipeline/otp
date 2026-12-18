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
import groovy.transform.CompileDynamic
import groovy.util.logging.Slf4j

import de.dkfz.tbi.otp.utils.CollectionUtils
import de.dkfz.tbi.otp.workflow.WorkflowCreateState

/**
 * Provides the {@link DataSetImportInstance}s for the creation of their workflow runs, see the DataSetImportWorkflowCreatorScheduler.
 */
@Slf4j
@Transactional(readOnly = true)
class DataSetImportInstanceService {

    private static final String QUERY_WAITING_AND_ALLOWED_IMPORT_INSTANCE = """
        select imp
        from DataSetImportInstance imp
        where imp.state = :waiting
        and not exists (
            select imp2.id
            from DataSetImportInstance imp2
            join imp2.dataSets ds2
            where imp2.state = :processing
            and ds2.project in (
                select ds3.project
                from DataSetImportInstance imp3
                join imp3.dataSets ds3
                where imp3 = imp
            )
        )
        order by imp.priority.priority desc, imp.id asc
        """

    /**
     * Returns the waiting instance with the highest priority, and of those the one with the lowest id, whose projects do not overlap with
     * the ones of an instance in state PROCESSING, or null if there is none.
     */
    DataSetImportInstance waiting() {
        return CollectionUtils.atMostOneElement(DataSetImportInstance.executeQuery(
                QUERY_WAITING_AND_ALLOWED_IMPORT_INSTANCE,
                [
                        waiting   : WorkflowCreateState.WAITING,
                        processing: WorkflowCreateState.PROCESSING,
                ],
                [max: 1],
        ) as List<DataSetImportInstance>)
    }

    @CompileDynamic
    int countInstancesInWaitingState() {
        return DataSetImportInstance.countByState(WorkflowCreateState.WAITING)
    }

    @Transactional(readOnly = false)
    void updateState(long id, WorkflowCreateState state) {
        DataSetImportInstance instance = DataSetImportInstance.get(id)
        instance.state = state
        instance.save(flush: true)
    }

    /**
     * Changes all instances in state PROCESSING back to WAITING. This is meant for the case, OTP is shut down while an instance is processed.
     * Should only be called during startup.
     */
    @Transactional(readOnly = false)
    @CompileDynamic
    void changeProcessToWait() {
        DataSetImportInstance.findAllByState(WorkflowCreateState.PROCESSING).each { DataSetImportInstance instance ->
            log.info("Change DataSetImportInstance ${instance.id} from ${WorkflowCreateState.PROCESSING} back to ${WorkflowCreateState.WAITING}")
            updateState(instance.id, WorkflowCreateState.WAITING)
        }
    }
}
