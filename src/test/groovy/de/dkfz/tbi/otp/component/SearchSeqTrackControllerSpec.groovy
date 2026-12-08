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
package de.dkfz.tbi.otp.component

import grails.testing.gorm.DataTest
import grails.testing.web.controllers.ControllerUnitTest
import org.springframework.http.HttpStatus
import spock.lang.Specification

import de.dkfz.tbi.otp.MultiInput
import de.dkfz.tbi.otp.MultiInputParseResult
import de.dkfz.tbi.otp.SearchExternallyProcessedBamFileService
import de.dkfz.tbi.otp.SearchSeqTrackService
import de.dkfz.tbi.otp.dataprocessing.ExternallyProcessedBamFile
import de.dkfz.tbi.otp.dataprocessing.RoddyBamFile
import de.dkfz.tbi.otp.domainFactory.DomainFactoryCore
import de.dkfz.tbi.otp.ngsdata.*
import de.dkfz.tbi.otp.project.Project
import de.dkfz.tbi.otp.workflow.TriggerWorkflowsService

class SearchSeqTrackControllerSpec extends Specification implements ControllerUnitTest<SearchSeqTrackController>, DataTest, DomainFactoryCore {

    @Override
    Class[] getDomainClassesToMock() {
        return [
                FastqFile,
                IlseSubmission,
                Individual,
                Project,
                RawSequenceFile,
                Sample,
                SampleType,
                SeqTrack,
                SeqType,
        ]
    }

    void setup() {
        controller.searchSeqTrackService = Mock(SearchSeqTrackService)
        controller.seqTrackService = Mock(SeqTrackService)
        controller.triggerWorkflowsService = Mock(TriggerWorkflowsService)
        controller.searchExternallyProcessedBamFileService = Mock(SearchExternallyProcessedBamFileService)
        request.method = 'POST'
        params['redirect[controller]'] = 'triggerWorkflows'
        params['redirect[action]'] = 'generateWarnings'
    }

    void "searchSeqTrackByPidSeqType, splits the input and searches by the found individuals"() {
        given:
        Individual individual = createIndividual(pid: 'pid1')
        SeqType seqType = createSeqType()
        SeqTrack seqTrack = new SeqTrack()
        seqTrack.id = 5
        params.input = 'pid1, unknownPid'
        params['seqTypes[]'] = seqType.id.toString()

        when:
        controller.searchSeqTrackByPidSeqType()

        then:
        1 * controller.searchSeqTrackService.parseDelimitedList('pid1, unknownPid') >> ['pid1', 'unknownPid']
        1 * controller.searchSeqTrackService.getAllSeqTracksByIndividualsAndSeqTypes([individual] as Set, [seqType] as Set) >> ([seqTrack] as Set)
        1 * controller.searchExternallyProcessedBamFileService.getAllExternallyProcessedBamFilesByIndividualsAndSeqTypes(_, _) >> ([] as Set)
        response.status == HttpStatus.FOUND.value()
        response.redirectedUrl == '/triggerWorkflows/generateWarnings'
        flash.seqTrackIds == [5L]
        (flash.message as List) == ['unknownPid']
    }

    void "searchSeqTrackBySeqTrackId, splits the input and returns the found seqTracks and the missing IDs"() {
        given:
        SeqTrack seqTrack = createSeqTrack()
        params.input = "${seqTrack.id};999999"

        when:
        controller.searchSeqTrackBySeqTrackId()

        then:
        1 * controller.searchSeqTrackService.parseDelimitedList("${seqTrack.id};999999") >> [seqTrack.id.toString(), '999999']
        response.status == HttpStatus.FOUND.value()
        flash.seqTrackIds == [seqTrack.id]
        (flash.message as List) == ['999999']
    }

    void "searchSeqTrackByIlseNumber, splits the input and searches by the found ILSe submissions"() {
        given:
        IlseSubmission ilseSubmission = createIlseSubmission(ilseNumber: 1234)
        SeqTrack seqTrack = new SeqTrack()
        seqTrack.id = 7
        params.input = '1234 2345'

        when:
        controller.searchSeqTrackByIlseNumber()

        then:
        1 * controller.searchSeqTrackService.parseDelimitedList('1234 2345') >> ['1234', '2345']
        1 * controller.searchSeqTrackService.getAllSeqTracksByIlseSubmissions([ilseSubmission] as Set) >> ([seqTrack] as Set)
        response.status == HttpStatus.FOUND.value()
        flash.seqTrackIds == [7L]
        (flash.message as List) == ['2345']
    }

    void "searchSeqTrackByBamId, when no BAM file is found, then report all BAM IDs as missing"() {
        given:
        params.input = '11,12'

        when:
        controller.searchSeqTrackByBamId()

        then:
        1 * controller.searchSeqTrackService.parseDelimitedList('11,12') >> ['11', '12']
        1 * controller.triggerWorkflowsService.getSeqTracksByBamIds([11L, 12L] as Set) >> []
        1 * controller.triggerWorkflowsService.getExternalBamFiles([11L, 12L] as Set) >> []
        1 * controller.triggerWorkflowsService.getBamFiles([]) >> []
        response.status == HttpStatus.FOUND.value()
        flash.seqTrackIds == []
        (flash.message as List) == ['11', '12']
    }

    void "searchSeqTrackByBamId, when a BAM file and an external BAM file are found, then return both and report only the missing BAM ID"() {
        given:
        SeqTrack seqTrack = createSeqTrack()
        RoddyBamFile bamFile = new RoddyBamFile()
        bamFile.id = 11
        ExternallyProcessedBamFile extBamFile = new ExternallyProcessedBamFile()
        extBamFile.id = 12
        params.input = '11,12;13'

        when:
        controller.searchSeqTrackByBamId()

        then:
        1 * controller.searchSeqTrackService.parseDelimitedList('11,12;13') >> ['11', '12', '13']
        1 * controller.triggerWorkflowsService.getSeqTracksByBamIds([11L, 12L, 13L] as Set) >> [seqTrack]
        1 * controller.triggerWorkflowsService.getExternalBamFiles([11L, 12L, 13L] as Set) >> [extBamFile]
        1 * controller.triggerWorkflowsService.getBamFiles([seqTrack.id]) >> [bamFile]
        response.status == HttpStatus.FOUND.value()
        flash.seqTrackIds == [seqTrack.id]
        flash.extBamFileIds == [12L]
        (flash.message as List) == ['13']
    }

    void "#action, when the input is not numeric, then answer 400"() {
        given:
        params.input = '12 abc'

        when:
        controller."${action}"()

        then:
        1 * controller.searchSeqTrackService.parseDelimitedList('12 abc') >> ['12', 'abc']
        0 * controller.searchSeqTrackService.getAllSeqTracksByIlseSubmissions(_)
        0 * controller.triggerWorkflowsService._
        response.status == HttpStatus.BAD_REQUEST.value()
        response.json.message.contains('abc')

        where:
        action << ['searchSeqTrackBySeqTrackId', 'searchSeqTrackByIlseNumber', 'searchSeqTrackByBamId']
    }

    void "searchSeqTrackByMultiInput, searches once per parsed line and reports lines without result by their input text"() {
        given:
        SeqTrack seqTrack = new SeqTrack()
        seqTrack.id = 3
        ExternallyProcessedBamFile bamFile = new ExternallyProcessedBamFile()
        bamFile.id = 4
        MultiInput found = new MultiInput('pid1', 'tumor', 'WGS', SequencingReadType.PAIRED, false)
        MultiInput notFound = new MultiInput('pid2', 'control', 'WES', SequencingReadType.PAIRED, true)
        params.input = 'some input'

        when:
        controller.searchSeqTrackByMultiInput()

        then:
        1 * controller.searchSeqTrackService.parseMultiInput('some input') >> new MultiInputParseResult([found, notFound], [])
        1 * controller.seqTrackService.getSeqTracksByMultiInput('pid1', 'tumor', 'WGS', 'PAIRED', false) >> [seqTrack]
        1 * controller.searchExternallyProcessedBamFileService.getExternallyProcessedBamFilesByMultiInput('pid1', 'tumor', 'WGS', 'PAIRED', false) >> [bamFile]
        1 * controller.seqTrackService.getSeqTracksByMultiInput('pid2', 'control', 'WES', 'PAIRED', true) >> []
        1 * controller.searchExternallyProcessedBamFileService.getExternallyProcessedBamFilesByMultiInput('pid2', 'control', 'WES', 'PAIRED', true) >> []
        response.status == HttpStatus.FOUND.value()
        flash.seqTrackIds == [3L]
        flash.extBamFileIds == [4L]
        (flash.message as List) == ['pid2 control WES PAIRED true']
    }

    void "searchSeqTrackByMultiInput, when lines are duplicated, then search each distinct line only once"() {
        given:
        SeqTrack seqTrack = new SeqTrack()
        seqTrack.id = 3
        params.input = 'some input'

        when:
        controller.searchSeqTrackByMultiInput()

        then:
        1 * controller.searchSeqTrackService.parseMultiInput('some input') >> new MultiInputParseResult([
                new MultiInput('pid1', 'tumor', 'WGS', SequencingReadType.PAIRED, false),
                new MultiInput('pid2', 'control', 'WES', SequencingReadType.PAIRED, true),
                new MultiInput('pid1', 'tumor', 'WGS', SequencingReadType.PAIRED, false),
                new MultiInput('pid2', 'control', 'WES', SequencingReadType.PAIRED, true),
        ], [])
        1 * controller.seqTrackService.getSeqTracksByMultiInput('pid1', 'tumor', 'WGS', 'PAIRED', false) >> [seqTrack]
        1 * controller.searchExternallyProcessedBamFileService.getExternallyProcessedBamFilesByMultiInput('pid1', 'tumor', 'WGS', 'PAIRED', false) >> []
        1 * controller.seqTrackService.getSeqTracksByMultiInput('pid2', 'control', 'WES', 'PAIRED', true) >> []
        1 * controller.searchExternallyProcessedBamFileService.getExternallyProcessedBamFilesByMultiInput('pid2', 'control', 'WES', 'PAIRED', true) >> []
        response.status == HttpStatus.FOUND.value()
        flash.seqTrackIds == [3L]
        (flash.message as List) == ['pid2 control WES PAIRED true']
    }

    void "searchSeqTrackByMultiInput, when lines are invalid, then answer 400 naming the line numbers and do not search"() {
        given:
        messageSource.addMessage('triggerWorkflows.error.invalidMultiInputLines', request.locale, 'Invalid lines: {0}')
        params.input = 'some input'

        when:
        controller.searchSeqTrackByMultiInput()

        then:
        1 * controller.searchSeqTrackService.parseMultiInput('some input') >> new MultiInputParseResult(
                [new MultiInput('pid1', 'tumor', 'WGS', SequencingReadType.PAIRED, false)], [2, 5])
        0 * controller.seqTrackService._
        0 * controller.searchExternallyProcessedBamFileService._
        response.status == HttpStatus.BAD_REQUEST.value()
        response.json.message == 'Invalid lines: 2, 5'
    }

    void "searchSeqTrackByMultiInput, when the search of a line fails an assertion, then answer 400 with its message"() {
        given:
        params.input = 'some input'

        when:
        controller.searchSeqTrackByMultiInput()

        then:
        1 * controller.searchSeqTrackService.parseMultiInput('some input') >> new MultiInputParseResult(
                [new MultiInput('pid1', 'tumor', 'WGS', SequencingReadType.PAIRED, false)], [])
        1 * controller.seqTrackService.getSeqTracksByMultiInput('pid1', 'tumor', 'WGS', 'PAIRED', false) >> {
            throw new AssertionError('the lookup failed')
        }
        response.status == HttpStatus.BAD_REQUEST.value()
        (response.json.message as List) == ['the lookup failed']
    }
}
