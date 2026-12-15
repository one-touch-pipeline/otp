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
package de.dkfz.tbi.otp.ngsdata

import grails.testing.gorm.DataTest
import grails.testing.web.controllers.ControllerUnitTest
import spock.lang.Specification

import de.dkfz.tbi.otp.dataCorrection.DataSwapService
import de.dkfz.tbi.otp.domainFactory.DomainFactoryCore
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.utils.MessageSourceService
import de.dkfz.tbi.otp.workflowExecution.ProcessingPriority

import static javax.servlet.http.HttpServletResponse.SC_OK

class SequenceControllerSpec extends Specification implements ControllerUnitTest<SequenceController>, DataTest, DomainFactoryCore {

    @Override
    Class[] getDomainClassesToMock() {
        return [
                RawSequenceFile,
                ProcessingPriority,
                Project,
                SeqTrack,
                Sequence,
        ]
    }

    void "test exportAll to ensure that both header and content have the correct number of columns"() {
        given:
        Sequence sequence = DomainFactory.createSequence()
        createSeqTrack(id: sequence.seqTrackId)
        controller.seqTrackService = Mock(SeqTrackService) {
            1 * listSequences(*_) >> [sequence]
        }
        int expectedNumberOfColumns = 24

        when:
        controller.exportAll()

        then:
        controller.response.status == SC_OK
        (controller.response.text as String).split("\n").every {
            it.split(",", -1).size() == expectedNumberOfColumns
        }
    }

    void "test sampleSwapTemplate to ensure that both header and content have the correct number of columns"() {
        given:
        Sequence sequence = DomainFactory.createSequence()
        createSeqTrack(id: sequence.seqTrackId)
        controller.seqTrackService = Mock(SeqTrackService) {
            1 * listSequences(*_) >> [sequence]
        }
        controller.dataSwapService = new DataSwapService()
        controller.dataSwapService.messageSourceService = Mock(MessageSourceService) {
            _ * getMessage(_) >> { args -> args[0] }
        }
        int expectedNumberOfColumns = 20

        when:
        controller.sampleSwapTemplate()

        then:
        controller.response.status == SC_OK
        (controller.response.text as String).split("\n").every {
            it.split(",", -1).size() == expectedNumberOfColumns
        }
    }

    void "test ghgaExport has the correct column count, includes withdrawn lane status, and that duplicate sequences are reduced to one row"() {
        given:
        Map sampleProperties = [
                sampleId      : 1L,
                projectName   : "project",
                pid           : "patient",
                sampleTypeName: "tumor",
                libraryLayout : "PAIRED",
        ]
        Sequence normalSequence = DomainFactory.createSequence(sampleProperties + [seqTypeDisplayName: "WGS"])
        Sequence withdrawnSequence = DomainFactory.createSequence(sampleProperties + [seqTypeDisplayName: "WGS", fileWithdrawn: true])
        Sequence wesSequence = DomainFactory.createSequence(sampleProperties + [seqTypeDisplayName: "WES"])
        controller.seqTrackService = Mock(SeqTrackService) {
            1 * listSequences(*_) >> [normalSequence, withdrawnSequence, wesSequence]
        }

        when:
        controller.ghgaExport()

        then:
        controller.response.status == SC_OK
        String[] lines = (controller.response.text as String).split("\n")
        lines.size() == 3 // header + one data row per sequencing type
        lines.every { it.split(",", -1).size() == 22 }
        lines[0].split(",", -1).last() == "Has withdrawn lanes"
        lines[1].split(",", -1).last() == "true"
        lines[2].split(",", -1).last() == "false"
    }
}
