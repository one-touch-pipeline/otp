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
package de.dkfz.tbi.otp.workflowExecution

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.TransactionStatus

import de.dkfz.tbi.otp.AbstractIntegrationSpecWithoutRollbackAnnotation
import de.dkfz.tbi.otp.dataprocessing.ProcessingOption
import de.dkfz.tbi.otp.domainFactory.workflowSystem.WorkflowSystemDomainFactory
import de.dkfz.tbi.otp.utils.SessionUtils
import de.dkfz.tbi.otp.workflowExecution.log.WorkflowMessageLog

class LogServiceIntegrationSpec extends AbstractIntegrationSpecWithoutRollbackAnnotation implements WorkflowSystemDomainFactory {

    @Autowired
    LogService logService

    /**
     * The rollback shows which transaction the entry was written in: an entry of the current transaction is rolled back,
     * an entry of a new transaction survives. Writing in the current transaction avoids waiting on its own locks (otp-3131).
     */
    void "addSimpleLogEntryInCurrentTransaction, when the current transaction is rolled back, then the message is rolled back too"() {
        given:
        WorkflowStep workflowStep = SessionUtils.withTransaction {
            findOrCreateProcessingOption(ProcessingOption.OptionName.OTP_SYSTEM_USER, "SYSTEM")
            return createWorkflowStep()
        }

        when:
        SessionUtils.withTransaction { TransactionStatus status ->
            WorkflowStep step = WorkflowStep.get(workflowStep.id)
            logService.addSimpleLogEntryInCurrentTransaction(step, "in current transaction")
            logService.addSimpleLogEntry(step, "in new transaction")
            status.setRollbackOnly()
        }

        then:
        SessionUtils.withTransaction {
            WorkflowMessageLog.all*.message
        } == ["in new transaction"]
    }
}
