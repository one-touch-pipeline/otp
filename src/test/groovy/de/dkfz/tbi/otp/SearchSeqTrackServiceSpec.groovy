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
package de.dkfz.tbi.otp

import grails.test.hibernate.HibernateSpec
import grails.testing.services.ServiceUnitTest

import de.dkfz.tbi.TestCase
import de.dkfz.tbi.otp.dataprocessing.*
import de.dkfz.tbi.otp.domainFactory.workflowSystem.WorkflowSystemDomainFactory
import de.dkfz.tbi.otp.ngsdata.*
import de.dkfz.tbi.otp.project.Project

class SearchSeqTrackServiceSpec extends HibernateSpec implements ServiceUnitTest<SearchSeqTrackService>, WorkflowSystemDomainFactory {

    @Override
    List<Class> getDomainClasses() {
        return [
                AbstractBamFile,
                ExternalMergingWorkPackage,
                ExternallyProcessedBamFile,
                FastqFile,
                Individual,
                MergingWorkPackage,
                Project,
                RawSequenceFile,
                ReferenceGenomeProjectSeqType,
                RoddyBamFile,
                Sample,
                SampleType,
                SeqTrack,
                SeqType,
        ]
    }

    void "run getAllSeqTracksByProjectAndSeqTypes, should return the expected seqTracks"() {
        given:
        final SeqType st1 = createSeqTypePaired()
        final SeqType st2 = createSeqTypePaired()
        final SeqType st3 = createSeqTypePaired()

        final Project project = createProject()
        final Individual individual = createIndividual(project: project)
        final SeqTrack seqTrack1 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st1,
        ])
        final SeqTrack seqTrack2 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st2,
        ])

        createSeqTrackWithTwoFastqFile([
                sample: createSample(),
                seqType: st2,
        ])

        final SeqTrack seqTrack4 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st3,
        ])

        Set<SeqTrack> result = [seqTrack1, seqTrack2, seqTrack4] as Set

        when:
        Set<SeqTrack> seqTracks = service.getAllSeqTracksByProjectAndSeqTypes(
                project,
                [st1, st2, st3] as Set
        )

        then:
        TestCase.assertContainSame(seqTracks, result)
    }

    void "run getAllSeqTracksByIndividualsAndSeqTypes, should return the expected seqTracks"() {
        given:
        final SeqType st1 = createSeqTypePaired()
        final SeqType st2 = createSeqTypePaired()

        Project project = createProject()
        Individual individual1 = createIndividual([
                project: project,
                pid: 'ind_1',
        ])
        Individual individual2 = createIndividual([
                project: project,
                pid: 'ind_2',
        ])
        Individual individual3 = createIndividual([
                project: project,
                pid: 'ind_3',
        ])
        SeqTrack seqTrack1 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual1),
                seqType: st1,
        ])
        SeqTrack seqTrack2 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual2),
                seqType: st2,
        ])

        // this seqTrack below shouldn't be in the found list
        createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual3),
                seqType: st2,
        ])

        when:
        Set<SeqTrack> seqTracks = service.getAllSeqTracksByIndividualsAndSeqTypes(
                [individual1, individual2] as Set,
                [st1, st2] as Set,
        )

        then:
        seqTracks.size() == 2
        TestCase.assertContainSame(seqTracks, [seqTrack1, seqTrack2])
    }

    void "run getAllSeqTracksByLaneIds, should return the expected seqTracks"() {
        given:
        final SeqType st1 = createSeqTypePaired(name: SeqTypeNames.EXOME.seqTypeName)
        final SeqType st2 = createSeqTypePaired(name: SeqTypeNames.WHOLE_GENOME.seqTypeName)

        Project project = createProject()
        Individual individual = createIndividual([
                project: project,
        ])
        SeqTrack seqTrack1 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st1,
        ])
        SeqTrack seqTrack2 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st2,
        ])

        // this seqTrack below shouldn't be in the found list
        createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st2,
        ])

        when:
        Set<SeqTrack> seqTracks = service.getAllSeqTracksByLaneIds([seqTrack1.id, seqTrack2.id] as Set)

        then:
        seqTracks.size() == 2
        TestCase.assertContainSame(seqTracks, [seqTrack1, seqTrack2])
    }

    void "run getAllSeqTracksByIlseSubmissions, should return the expected seqTracks"() {
        given:
        final SeqType st1 = createSeqTypePaired(name: SeqTypeNames.EXOME.seqTypeName)
        final SeqType st2 = createSeqTypePaired(name: SeqTypeNames.WHOLE_GENOME.seqTypeName)

        final IlseSubmission ilseSubmission1 = createIlseSubmission(ilseNumber: 1234)
        final IlseSubmission ilseSubmission2 = createIlseSubmission(ilseNumber: 2345)
        final IlseSubmission ilseSubmission3 = createIlseSubmission(ilseNumber: 3456)

        Project project = createProject()
        Individual individual = createIndividual([
                project: project,
        ])
        SeqTrack seqTrack1 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st1,
                ilseSubmission: ilseSubmission1,
        ])
        SeqTrack seqTrack2 = createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st2,
                ilseSubmission: ilseSubmission2,
        ])

        // this seqTrack below shouldn't be in the found list
        createSeqTrackWithTwoFastqFile([
                sample: createSample(individual: individual),
                seqType: st2,
                ilseSubmission: ilseSubmission3,
        ])

        when:
        Set<SeqTrack> seqTracks = service.getAllSeqTracksByIlseSubmissions([ilseSubmission1, ilseSubmission2] as Set)

        then:
        seqTracks.size() == 2
        TestCase.assertContainSame(seqTracks, [seqTrack1, seqTrack2])
    }

    void "parseDelimitedList, when input is '#input', then return #expected"() {
        expect:
        service.parseDelimitedList(input) == expected

        where:
        input                      || expected
        null                       || []
        ''                         || []
        '  \t\n '                  || []
        'a'                        || ['a']
        'a b c'                    || ['a', 'b', 'c']
        ' a,b;c\td\ne\r\nf '       || ['a', 'b', 'c', 'd', 'e', 'f']
        ',,a;;b , c;'              || ['a', 'b', 'c']
        'c b a b'                  || ['c', 'b', 'a', 'b']
    }

    // the old client-side split used the JavaScript \s, which also matches these Unicode spaces
    void "parseDelimitedList, when values are separated by Unicode space #name, then split them like the browser did"() {
        expect:
        service.parseDelimitedList("${separator}a${separator}b ${separator} c${separator}") == ['a', 'b', 'c']

        where:
        name                         | separator
        'no-break space'             | '\u00A0'
        'ogham space mark'           | '\u1680'
        'en quad'                    | '\u2000'
        'em space'                   | '\u2003'
        'hair space'                 | '\u200A'
        'line separator'             | '\u2028'
        'paragraph separator'        | '\u2029'
        'narrow no-break space'      | '\u202F'
        'medium mathematical space'  | '\u205F'
        'ideographic space'          | '\u3000'
        'zero width no-break space'  | '\uFEFF'
    }

    void "parseDelimitedList, when input only contains Unicode spaces, then return an empty list"() {
        expect:
        service.parseDelimitedList('\u00A0\u3000\uFEFF') == []
    }

    void "parseMultiInput, when lines use mixed separators, blank lines, and different line endings, then return one entry per line in input order"() {
        given:
        String input = [
                'pid1;sampleType1, seqType1 \t PAIRED ,true ',
                '',
                'pid2;sampleType2\t seqType2, SINGLE ;FALSE,',
                '   \t ',
                ' pid3,sampleType3, seqType3 ; PAIRED ,False;\r',
                'pid4 sampleType4 seqType4 PAIRED TRUE',
                '\u00A0pid5\u00A0sampleType5\u3000seqType5\uFEFFPAIRED\u202Ffalse\u00A0',
        ].join('\n') + '\n'

        when:
        MultiInputParseResult result = service.parseMultiInput(input)

        then:
        result.invalidLineNumbers == []
        result.entries == [
                new MultiInput('pid1', 'sampleType1', 'seqType1', SequencingReadType.PAIRED, true),
                new MultiInput('pid2', 'sampleType2', 'seqType2', SequencingReadType.SINGLE, false),
                new MultiInput('pid3', 'sampleType3', 'seqType3', SequencingReadType.PAIRED, false),
                new MultiInput('pid4', 'sampleType4', 'seqType4', SequencingReadType.PAIRED, true),
                new MultiInput('pid5', 'sampleType5', 'seqType5', SequencingReadType.PAIRED, false),
        ]
    }

    void "parseMultiInput, when input is '#input', then return no entries and no invalid lines"() {
        when:
        MultiInputParseResult result = service.parseMultiInput(input)

        then:
        result.entries == []
        result.invalidLineNumbers == []

        where:
        input << [null, '', '\n', ' \r\n \t \n']
    }

    void "parseMultiInput, when some lines are invalid, then report all invalid line numbers and keep the valid entries"() {
        given:
        String input = [
                'pid1 sampleType1 seqType1 PAIRED true',
                'pid2 sampleType2 seqType2 PAIRED',
                'pid3 sampleType3 seqType3 PAIRED false',
                '',
                'pid5 sampleType5 seqType5 PAIRED true extra',
                'pid6 sampleType6 seqType6 PAIRED yes',
                'pid7 sampleType7 seqType7 UNKNOWN true',
        ].join('\n')

        when:
        MultiInputParseResult result = service.parseMultiInput(input)

        then:
        result.invalidLineNumbers == [2, 5, 6, 7]
        result.entries*.pid == ['pid1', 'pid3']
    }

    void "parseMultiInput, when the read type is '#readTypeName', then convert it to #expected"() {
        expect:
        service.parseMultiInput("pid sampleType seqType ${readTypeName} true").entries*.readType == [expected]

        where:
        readTypeName || expected
        'SINGLE'     || SequencingReadType.SINGLE
        'PAIRED'     || SequencingReadType.PAIRED
        'paired'     || SequencingReadType.PAIRED
        'MATE_PAIR'  || SequencingReadType.MATE_PAIR
    }

    void "parseMultiInput, when a valid line is followed by a line of only #name, then the invalid line numbers are #expected"() {
        when:
        MultiInputParseResult result = service.parseMultiInput("pid1 sampleType1 seqType1 PAIRED true\n${line}")

        then:
        result.entries*.pid == ['pid1']
        result.invalidLineNumbers == expected

        where:
        name                             | line                  || expected
        'delimiters'                     | ',,,;'                || [2]
        'delimiters and spaces'          | ' , ;\t'              || [2]
        'delimiters and Unicode spaces'  | '\u00A0,\u3000'     || [2]
        'spaces'                         | ' \t '                || []
        'Unicode spaces'                 | '\u00A0\u3000\uFEFF' || []
    }

    void "parseMultiInput, when input has 2000 valid lines, then return 2000 entries in input order"() {
        given:
        List<String> pids = (1..2000).collect { "pid${it}".toString() }
        String input = pids.collect { "${it} sampleType seqType PAIRED false" }.join('\n')

        when:
        MultiInputParseResult result = service.parseMultiInput(input)

        then:
        result.invalidLineNumbers == []
        result.entries.size() == 2000
        result.entries*.pid == pids
    }
}
