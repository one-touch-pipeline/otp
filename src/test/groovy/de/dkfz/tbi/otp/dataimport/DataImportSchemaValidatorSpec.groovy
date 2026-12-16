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
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import groovy.json.JsonOutput
import spock.lang.Specification
import spock.lang.Unroll

import de.dkfz.tbi.otp.utils.Result

import static de.dkfz.tbi.otp.dataimport.DataImportSchemaValidator.ROOT

class DataImportSchemaValidatorSpec extends Specification {

    static final String VALID_SCHEMA = '''
        {
          "$schema": "https://json-schema.org/draft/2020-12/schema",
          "type": "object",
          "properties": {
            "project":  { "type": "string", "otpKeyType": "PROJECT" },
            "file":     { "type": "string", "otpKeyType": "FILE" },
            "md5":      { "type": "string", "otpKeyType": "MD5SUM", "pattern": "^[0-9a-f]{32}$" },
            "sampleId": { "type": "string", "otpKeyType": "DATA" }
          },
          "required": ["project", "file"]
        }
        '''

    /** location of a syntax error, e.g. "line 2, column 5" */
    static final String TEXT_POSITION = /line \d+, column \d+/

    static final Map<String, String> VALID_ROW = [project: 'p', file: '/path/to/file.txt']

    static final Map<String, Object> VALID_REQUEST = [dataType: 'ONT', version: 3, ticketNumber: 12345, rows: [VALID_ROW]]

    /** row schema with a local reference, valid for the path "/a" and invalid for "rel" */
    static final String SCHEMA_WITH_REFERENCE = '''
        {
          "$defs": { "path": { "type": "string", "pattern": "^/" } },
          "type": "object",
          "properties": {
            "project": { "type": "string", "otpKeyType": "PROJECT" },
            "file":    { "$ref": "#/$defs/path", "otpKeyType": "FILE" }
          },
          "required": ["project", "file"]
        }
        '''

    /** row schema with keys of each type checked beyond the schema, without restricting their values */
    static final String SCHEMA_WITH_PATHS = '''
        {
          "type": "object",
          "properties": {
            "project": { "type": "string", "otpKeyType": "PROJECT" },
            "file":    { "type": "string", "otpKeyType": "FILE" },
            "dir":     { "type": "string", "otpKeyType": "DIRECTORY" },
            "md5":     { "type": "string", "otpKeyType": "MD5SUM" }
          },
          "required": ["project"]
        }
        '''

    private static DataTypeVersion createVersion(String name = 'ONT', int version = 3, String rowSchema = VALID_SCHEMA) {
        return new DataTypeVersion(dataType: new DataType(name: name), dataTypeVersion: version, rawJsonSchema: rowSchema)
    }

    void "validateRowSchema, when schema is valid, then return no errors"() {
        expect:
        DataImportSchemaValidator.validateRowSchema(VALID_SCHEMA) == []
        DataImportSchemaValidator.isValidRowSchema(VALID_SCHEMA)
    }

    void "validateRowSchema, when schema declares no dialect, then it is validated as draft 2020-12 and returns no errors"() {
        expect:
        DataImportSchemaValidator.validateRowSchema('{"type": "object", "properties": {"p": {"otpKeyType": "PROJECT"}}, "required": ["p"]}') == []
    }

    void "validateRowSchema, when schema uses an internal reference, then return no errors"() {
        given:
        String schema = '''
            {
              "$schema": "https://json-schema.org/draft/2020-12/schema",
              "$defs": { "path": { "type": "string", "pattern": "^/" } },
              "type": "object",
              "properties": {
                "project": { "type": "string", "otpKeyType": "PROJECT" },
                "file":    { "$ref": "#/$defs/path", "otpKeyType": "FILE" }
              },
              "required": ["project"]
            }
            '''

        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == []
    }

    @Unroll
    void "validateRowSchema, when schema is '#schema', then return one error invalid json with the position in the text"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRowSchema(schema)

        then:
        errors.size() == 1
        errors[0].code == DataImportSchemaValidator.INVALID_JSON
        errors[0].location ==~ TEXT_POSITION
        errors[0].detail
        !DataImportSchemaValidator.isValidRowSchema(schema)

        where:
        schema << [null, '', '{', '{"type": "object",}', 'no json']
    }

    void "validateRowSchema, when the JSON is invalid in a later line, then the location is the line and column of the error"() {
        given:
        String schema = '{\n  "type": "object",\n  "properties": {}}\n}'

        expect:
        DataImportSchemaValidator.validateRowSchema(schema)*.location == ["line 4, column 1"]
    }

    @Unroll
    void "validateRowSchema, when schema violates the meta-schema (#name), then return code invalid schema at #location"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRowSchema(schema)

        then:
        errors
        errors*.code.unique() == [DataImportSchemaValidator.INVALID_SCHEMA]
        errors*.location.unique() == [location]
        errors.every { it.detail }

        where:
        name                   | schema                                                                               || location
        'not an object'        | '5'                                                                                  || ROOT
        'invalid type'         | '{"type": "notAType", "properties": {"p": {"otpKeyType": "PROJECT"}}}'               || '#/type'
        'required not a list'  | '{"type": "object", "required": "p", "properties": {"p": {"otpKeyType": "PROJECT"}}}' || '#/required'
        'properties not a map' | '{"type": "object", "properties": []}'                                               || '#/properties'
    }

    void "validateRowSchema, when schema violates the meta-schema at several locations, then return one error for each, without duplicates"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRowSchema(
                '{"type": "notAType", "required": "p", "properties": {"p": {"otpKeyType": "PROJECT"}}}')

        then:
        errors*.location.toSet() == ['#/type', '#/required'] as Set
        errors.unique(false) == errors
    }

    void "validateRowSchema, when schema references a remote resource, then return code invalid schema without loading it"() {
        given:
        // The TLD 'invalid' is reserved and never resolves (RFC 2606). A network access would fail with an UnknownHostException,
        // while the FileNotFoundException shows that no loader for remote resources is configured.
        String schema = '''
            {
              "type": "object",
              "properties": {
                "project": { "$ref": "https://otp.invalid/schema.json", "otpKeyType": "PROJECT" }
              },
              "required": ["project"]
            }
            '''

        expect:
        // Compared exactly on purpose: the message shows that no remote loader was used. If a library update changes the behavior,
        // this test fails and the offline validation has to be checked again.
        DataImportSchemaValidator.validateRowSchema(schema) == [
                error(DataImportSchemaValidator.INVALID_SCHEMA, ROOT, "java.io.FileNotFoundException: https://otp.invalid/schema.json"),
        ]
    }

    @Unroll
    void "validateRowSchema, when schema declares the unsupported dialect #dialect, then return code invalid schema instead of throwing an error"() {
        given:
        String schema = """{"\$schema": "${dialect}", "type": "object", "properties": {"p": {"otpKeyType": "PROJECT"}}, "required": ["p"]}"""

        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRowSchema(schema)

        then:
        errors*.code == [DataImportSchemaValidator.INVALID_SCHEMA]
        errors[0].location == ROOT
        errors[0].detail

        where:
        dialect << [
                'http://json-schema.org/draft-07/schema#',
                'https://json-schema.org/draft/2019-09/schema',
                'https://otp.invalid/unknown-dialect',
        ]
    }

    @Unroll
    void "validateRowSchema, when root is not an object schema (#name), then return code no object schema"() {
        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == [error(DataImportSchemaValidator.NO_OBJECT_SCHEMA, ROOT)]

        where:
        name          | schema
        'boolean'     | 'true'
        'no type'     | '{"properties": {"p": {"otpKeyType": "PROJECT"}}}'
        'type string' | '{"type": "string"}'
        'type list'   | '{"type": ["object", "null"], "properties": {"p": {"otpKeyType": "PROJECT"}}}'
    }

    @Unroll
    void "validateRowSchema, when properties are #name, then return code no properties"() {
        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == [error(DataImportSchemaValidator.NO_PROPERTIES, '#/properties')]

        where:
        name      | schema
        'missing' | '{"type": "object"}'
        'empty'   | '{"type": "object", "properties": {}}'
    }

    @Unroll
    void "validateRowSchema, when otpKeyType is #name, then return code invalid key type at the property"() {
        given:
        String schema = """{"type": "object", "properties": {"ok": {"otpKeyType": "PROJECT"}, "bad": ${property}}, "required": ["ok"]}"""

        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == [
                error(DataImportSchemaValidator.INVALID_KEY_TYPE, '#/properties/bad/otpKeyType', KeyType.values()*.name().join(", ")),
        ]

        where:
        name          | property
        'missing'     | '{"type": "string"}'
        'unknown'     | '{"otpKeyType": "UNKNOWN"}'
        'lower case'  | '{"otpKeyType": "file"}'
        'not a text'  | '{"otpKeyType": 1}'
        'null'        | '{"otpKeyType": null}'
        'bool schema' | 'true'
    }

    @Unroll
    void "validateRowSchema, when a property of type PROJECT is not required (#name), then return code project not required for each property"() {
        given:
        String schema = """{"type": "object", "properties": {
            "p1": {"otpKeyType": "PROJECT"}, "p2": {"otpKeyType": "PROJECT"}, "f": {"otpKeyType": "FILE"}}${required}}"""

        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == locations.collect { error(DataImportSchemaValidator.PROJECT_NOT_REQUIRED, it) }

        where:
        name               | required                    || locations
        'no required'      | ''                          || ['#/properties/p1', '#/properties/p2']
        'empty required'   | ', "required": []'          || ['#/properties/p1', '#/properties/p2']
        'only other keys'  | ', "required": ["f"]'       || ['#/properties/p1', '#/properties/p2']
        'only one project' | ', "required": ["p1", "f"]' || ['#/properties/p2']
    }

    void "validateRowSchema, when the properties of type PROJECT are required, then return no errors"() {
        given:
        String schema = '''{"type": "object", "properties": {
            "p1": {"otpKeyType": "PROJECT"}, "p2": {"otpKeyType": "PROJECT"}, "f": {"otpKeyType": "FILE"}}, "required": ["p2", "p1"]}'''

        expect:
        // more than one key of type PROJECT is rejected by DataTypeVersionValidator.validateKeys, not by the schema validation
        DataImportSchemaValidator.validateRowSchema(schema) == []
    }

    void "validateRowSchema, when several properties are invalid, then return one error for each property"() {
        given:
        String schema = '''{"type": "object", "properties": {
            "p": {"otpKeyType": "PROJECT"}, "a/b": {"otpKeyType": "UNKNOWN"}, "f": {"otpKeyType": "FILE"}, "c": {}}}'''

        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == [
                error(DataImportSchemaValidator.PROJECT_NOT_REQUIRED, '#/properties/p'),
                error(DataImportSchemaValidator.INVALID_KEY_TYPE, '#/properties/a~1b/otpKeyType', KeyType.values()*.name().join(", ")),
                error(DataImportSchemaValidator.INVALID_KEY_TYPE, '#/properties/c/otpKeyType', KeyType.values()*.name().join(", ")),
        ]
    }

    void "validateRowSchema, when schema contains a duplicate key, then return code invalid json at the duplicate"() {
        given:
        String schema = '''{"type": "object", "properties": {"p": {"otpKeyType": "PROJECT"}}, "required": ["p"],
            "properties": {"p": {"otpKeyType": "DATA"}}}'''

        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRowSchema(schema)

        then:
        errors*.code == [DataImportSchemaValidator.INVALID_JSON]
        errors[0].location.startsWith("line 2, ")
        errors[0].detail.contains("properties")
    }

    void "extractKeyTypes, when schema is valid, then return the key type of each property"() {
        expect:
        DataImportSchemaValidator.extractKeyTypes(VALID_SCHEMA) == [
                project : KeyType.PROJECT,
                file    : KeyType.FILE,
                md5     : KeyType.MD5SUM,
                sampleId: KeyType.DATA,
        ]
    }

    @Unroll
    void "location, when property names are #names, then return #expected"() {
        expect:
        DataImportSchemaValidator.location(names as String[]) == expected

        where:
        names              || expected
        []                 || '#'
        ['a']              || '#/a'
        ['a', 'b']         || '#/a/b'
        ['a/b', 'c~d', ''] || '#/a~1b/c~0d/'
    }

    @Unroll
    void "validateRow, when row is '#row', then return #expected"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRow(row, VALID_SCHEMA)

        then:
        errors*.code == expected

        where:
        row                                              || expected
        '{"project": "p", "file": "/f"}'                 || []
        '{"project": "p", "file": "/f", "other": 1}'     || []
        null                                             || [DataImportSchemaValidator.INVALID_JSON]
        '{'                                              || [DataImportSchemaValidator.INVALID_JSON]
        '"text"'                                         || [DataImportSchemaValidator.NO_OBJECT]
        '[]'                                             || [DataImportSchemaValidator.NO_OBJECT]
        '{"project": "p", "file": "../x", "file": "/f"}' || [DataImportSchemaValidator.INVALID_JSON]
    }

    void "validateRow, when row does not match the schema at several locations, then return one error not matching schema for each"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRow('{"project": 1, "md5": "x"}', VALID_SCHEMA)

        then:
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location.toSet() == [ROOT, '#/project', '#/md5'] as Set
        errors.find { it.location == ROOT }.detail.contains("file")
        errors.every { it.detail }
    }

    @Unroll
    void "validateRow, when the schema was #validatedCase validated and a value is invalid for its key type, then return no absolute path"() {
        given:
        if (validated) {
            DataImportSchemaValidator.validateRowSchema(VALID_SCHEMA)
        }

        expect:
        DataImportSchemaValidator.validateRow('{"project": "p", "file": "relative"}', VALID_SCHEMA) ==
                [error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/file')]

        where:
        validatedCase | validated
        'already'     | true
        'not yet'     | false
    }

    void "validateRow, when row does not match the schema and a value is invalid, then return only the schema errors"() {
        expect:
        DataImportSchemaValidator.validateRow('{"project": 1, "file": "relative"}', VALID_SCHEMA)*.code.unique() ==
                [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
    }

    @Unroll
    void "validateRowValues, when the value of type #keyType is #value, then return no absolute path"() {
        expect:
        DataImportSchemaValidator.validateRowValues("""{"key": ${value}}""", [key: keyType]) ==
                [error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/key')]

        where:
        [keyType, value] << [
                [KeyType.FILE, KeyType.DIRECTORY],
                ['"relative"', '"/with/../dots"', '"/with/./dot"', '"/ends/with/.."', '"/ends/with/."', '""', '5', '["/a"]'],
        ].combinations()
    }

    @Unroll
    void "validateRowValues, when the value of type MD5SUM is #value, then return invalid md5sum"() {
        expect:
        DataImportSchemaValidator.validateRowValues("""{"key": ${value}}""", [key: KeyType.MD5SUM]) ==
                [error(DataImportSchemaValidator.INVALID_MD5SUM, '#/key')]

        where:
        value << [
                '"0123456789abcdef"',
                '"0123456789abcdef0123456789abcdef0"',
                '"0123456789ABCDEF0123456789ABCDEF"',
                '"0123456789abcdef0123456789abcdeg"',
                '""',
                '5',
                '["0123456789abcdef0123456789abcdef"]',
        ]
    }

    @Unroll
    void "validateRowValues, when the value of type #keyType is #value, then return no errors"() {
        expect:
        DataImportSchemaValidator.validateRowValues("""{"key": ${value}}""", [key: keyType]) == []

        where:
        keyType           | value
        KeyType.FILE      | '"/abs/path"'
        KeyType.FILE      | '"/.hidden/..dir/a..b/file.txt."'
        KeyType.FILE      | 'null'
        KeyType.DIRECTORY | '"/abs/path"'
        KeyType.DIRECTORY | '"/.hidden/..dir/a..b/dir."'
        KeyType.DIRECTORY | 'null'
        KeyType.MD5SUM    | '"0123456789abcdef0123456789abcdef"'
        KeyType.MD5SUM    | 'null'
        KeyType.PROJECT   | '"relative"'
        KeyType.DATA      | '"relative"'
        KeyType.DATA      | '5'
    }

    @Unroll
    void "validateRowValues, when a key of type #keyType is missing in the row, then return no errors"() {
        expect:
        DataImportSchemaValidator.validateRowValues('{"other": "relative"}', [key: keyType]) == []

        where:
        keyType << KeyType.values()
    }

    void "validateRowValues, when several values are invalid, then return one error for each, sorted by key"() {
        expect:
        DataImportSchemaValidator.validateRowValues('{"c": "relative", "a": "/a/../b", "b": "x", "ok": "/ok"}',
                [c: KeyType.FILE, b: KeyType.MD5SUM, ok: KeyType.FILE, a: KeyType.DIRECTORY]) == [
                error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/a'),
                error(DataImportSchemaValidator.INVALID_MD5SUM, '#/b'),
                error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/c'),
        ]
    }

    @Unroll
    void "validateJsonObject, when value is '#json', then return #expected"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateJsonObject(json)

        then:
        errors*.code == expected

        where:
        json                      || expected
        '{"a": 1}'                || []
        '{}'                      || []
        '[]'                      || [DataImportSchemaValidator.NO_OBJECT]
        '5'                       || [DataImportSchemaValidator.NO_OBJECT]
        '[1, 2]'                  || [DataImportSchemaValidator.NO_OBJECT]
        '["a", "b"]'              || [DataImportSchemaValidator.NO_OBJECT]
        '{"a": 1,}'               || [DataImportSchemaValidator.INVALID_JSON]
        'no json'                 || [DataImportSchemaValidator.INVALID_JSON]
        '{"a": 1} x'              || [DataImportSchemaValidator.INVALID_JSON]
        '{"a": 1}}'               || [DataImportSchemaValidator.INVALID_JSON]
        '[1] [2]'                 || [DataImportSchemaValidator.INVALID_JSON]
        ''                        || [DataImportSchemaValidator.INVALID_JSON]
        '   '                     || [DataImportSchemaValidator.INVALID_JSON]
        null                      || [DataImportSchemaValidator.INVALID_JSON]
        '{"a": 1, "a": 2}'        || [DataImportSchemaValidator.INVALID_JSON]
        '{"a": {"b": 1, "b": 1}}' || [DataImportSchemaValidator.INVALID_JSON]
        '[{"a": 1, "a": 1}]'      || [DataImportSchemaValidator.INVALID_JSON]
    }

    void "validateJsonObject, when value is not an object, then the location is the root"() {
        expect:
        DataImportSchemaValidator.validateJsonObject('[1]') == [error(DataImportSchemaValidator.NO_OBJECT, ROOT)]
    }

    void "validateRowSchema, when called repeatedly, then the result stays the same"() {
        given:
        String invalidSchema = '{"type": "object", "properties": {"p": {"otpKeyType": "UNKNOWN"}}}'

        expect:
        DataImportSchemaValidator.validateRowSchema(VALID_SCHEMA) == []
        DataImportSchemaValidator.validateRowSchema(VALID_SCHEMA) == []
        DataImportSchemaValidator.validateRowSchema(invalidSchema)*.code == [DataImportSchemaValidator.INVALID_KEY_TYPE]
        DataImportSchemaValidator.validateRowSchema(invalidSchema)*.code == [DataImportSchemaValidator.INVALID_KEY_TYPE]
    }

    void "validateRow, when the schema was not validated before, then it is validated against the schema"() {
        given:
        String schema = '{"type": "object", "properties": {"other": {"type": "integer", "otpKeyType": "DATA"}}, "required": ["other"]}'

        expect:
        DataImportSchemaValidator.validateRow('{"other": 1}', schema) == []
        DataImportSchemaValidator.validateRow('{"other": "x"}', schema)*.code == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
    }

    void "validateRowSchema, when an invalid schema was used by validateRow before, then it is still invalid"() {
        given:
        // invalid, but with valid key types, since validateRow reads the key types of the schema, which has to be valid
        String invalidSchema = '{"type": "object", "properties": {"p": {"type": "string", "otpKeyType": "PROJECT"}}}'
        DataImportSchemaValidator.validateRow('{"p": "x"}', invalidSchema)

        expect:
        DataImportSchemaValidator.validateRowSchema(invalidSchema)*.code == [DataImportSchemaValidator.PROJECT_NOT_REQUIRED]
    }

    @Unroll
    void "validateRowSchema, when root \$id is '#id', then return relative id at #/\$id"() {
        given:
        String schema = """{"\$id": "${id}", "type": "object", "properties": {"p": {"otpKeyType": "PROJECT"}}, "required": ["p"]}"""

        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == [error(DataImportSchemaValidator.RELATIVE_ID, '#/$id', id)]
        !DataImportSchemaValidator.isValidRowSchema(schema)

        where:
        id << ['data-type/x/1', 'x', '../x', '/x', '//otp.invalid/x']
    }

    @Unroll
    void "validateRowSchema, when root \$id is the absolute '#id', then return no errors"() {
        given:
        String schema = """{"\$id": "${id}", "type": "object", "properties": {"p": {"otpKeyType": "PROJECT"}}, "required": ["p"]}"""

        expect:
        DataImportSchemaValidator.validateRowSchema(schema) == []

        where:
        id << ['urn:otp:test:absolute-id', 'https://otp.invalid/row.json']
    }

    void "buildRequestSchema, then the envelope requires the four fields, forbids additional properties and restricts types"() {
        when:
        JsonNode schema = DataImportSchemaValidator.buildRequestSchema(createVersion())

        then:
        schema.path('$schema').asText() == 'https://json-schema.org/draft/2020-12/schema'
        schema.path('type').asText() == 'object'
        schema.path('required').toList()*.asText() as Set == ['dataType', 'version', 'ticketNumber', 'rows'] as Set
        schema.path('additionalProperties').isBoolean()
        !schema.path('additionalProperties').asBoolean(true)
        schema.at('/properties/dataType/type').asText() == 'string'
        schema.at('/properties/version/type').asText() == 'integer'
        schema.at('/properties/ticketNumber/type').asText() == 'integer'
        schema.at('/properties/ticketNumber/minimum').asInt(-1) == 0
        schema.at('/properties/rows/type').asText() == 'array'
        schema.at('/properties/rows/minItems').asInt(-1) == 1
    }

    void "buildRequestSchema, then dataType and version are constants of the data type version"() {
        when:
        JsonNode schema = DataImportSchemaValidator.buildRequestSchema(createVersion('ONT', 3))

        then:
        schema.at('/properties/dataType/const').asText() == 'ONT'
        schema.at('/properties/version/const').isInt()
        schema.at('/properties/version/const').asInt() == 3
    }

    @Unroll
    void "buildRequestSchema, when row schema has #idCase, then rows.items is a copy with \$id #expected"() {
        given:
        JsonNode rowSchema = new ObjectMapper().readTree(VALID_SCHEMA)
        if (id) {
            ((ObjectNode) rowSchema).put('$id', id)
        }
        String rowSchemaText = rowSchema
        DataTypeVersion version = createVersion(name, 2, rowSchemaText)

        when:
        JsonNode schema = DataImportSchemaValidator.buildRequestSchema(version)

        then:
        JsonNode items = schema.at('/properties/rows/items')
        items.path('$id').asText() == expected
        items.path('properties') == rowSchema.path('properties')
        items.path('required') == rowSchema.path('required')
        version.rawJsonSchema == rowSchemaText

        where:
        idCase                 | name     | id                             || expected
        'no $id'               | 'ONT'    | null                           || 'urn:otp:data-type:ONT:2'
        'a name with space'    | 'ONT v1' | null                           || 'urn:otp:data-type:ONT%20v1:2'
        'a special name'       | 'a/b:c'  | null                           || 'urn:otp:data-type:a%2Fb%3Ac:2'
        'its own absolute $id' | 'ONT'    | 'https://otp.invalid/row.json' || 'https://otp.invalid/row.json'
    }

    @Unroll
    void "validateRequest, when request is valid with #count row(s), then return no errors"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: (1..count).collect { [project: "p${it}", file: "/path/${it}"] }])

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion()) == []

        where:
        count << [1, 3]
    }

    @Unroll
    void "validateRequest, when #field is missing, then return NOT_MATCHING_SCHEMA"() {
        given:
        String request = toJson(VALID_REQUEST.findAll { it.key != field })

        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(request, createVersion())

        then:
        errors.size() == 1
        errors[0].code == DataImportSchemaValidator.NOT_MATCHING_SCHEMA
        errors[0].location == ROOT
        errors[0].detail.contains("'${field}'")

        where:
        field << ['dataType', 'version', 'ticketNumber', 'rows']
    }

    @Unroll
    void "validateRequest, when #name, then return NOT_MATCHING_SCHEMA at #location"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + change), createVersion())

        then:
        errors
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location.unique() == [location]

        where:
        name                     | change                 || location
        'version is a string'    | [version: '3']         || '#/version'
        'version is a decimal'   | [version: 1.5]         || '#/version'
        'ticketNumber is string' | [ticketNumber: '123']  || '#/ticketNumber'
        'ticketNumber negative'  | [ticketNumber: -1]     || '#/ticketNumber'
        'dataType is a number'   | [dataType: 5]          || '#/dataType'
        'rows is an object'      | [rows: [:]]            || '#/rows'
        'rows is empty'          | [rows: []]             || '#/rows'
    }

    @Unroll
    void "validateRequest, when ticketNumber is #ticketNumber, then return no integer at #/ticketNumber"() {
        given:
        // not created with JsonOutput, since it does not keep the notation of the number
        String request = """{"dataType": "ONT", "version": 3, "ticketNumber": ${ticketNumber}, "rows": [{"project": "p", "file": "/a"}]}"""

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion()) == [error(DataImportSchemaValidator.NO_INTEGER, '#/ticketNumber')]

        where:
        ticketNumber << ['12345.0', '1e2', '-0.0', '9007199254740993.0']
    }

    void "validateRequest, when ticketNumber is a decimal and a path is invalid, then return both errors"() {
        given:
        String request = '{"dataType": "ONT", "version": 3, "ticketNumber": 12345.0, "rows": [{"project": "p", "file": "relative"}]}'

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion()) == [
                error(DataImportSchemaValidator.NO_INTEGER, '#/ticketNumber'),
                error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/rows/0/file'),
        ]
    }

    void "parseRequestEnvelope, when request matches the envelope with any rows and any data type, then return no errors"() {
        expect:
        DataImportSchemaValidator.parseRequestEnvelope(toJson(VALID_REQUEST + [dataType: 'other', version: 99, rows: [[any: 'row'], 5]])).success
    }

    @Unroll
    void "parseRequestEnvelope, when #name, then return NOT_MATCHING_SCHEMA at #location"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.parseRequestEnvelope(toJson(VALID_REQUEST.findAll { it.key != missing } + change)).error

        then:
        errors
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location.unique() == [location]

        where:
        name                     | missing        | change               || location
        'dataType is missing'    | 'dataType'     | [:]                  || ROOT
        'rows is missing'        | 'rows'         | [:]                  || ROOT
        'a field is unknown'     | null           | [other: 1]           || ROOT
        'ticketNumber is string' | null           | [ticketNumber: '1']  || '#/ticketNumber'
        'rows is empty'          | null           | [rows: []]           || '#/rows'
    }

    @Unroll
    void "extractTicketNumber, when ticketNumber is #ticketNumber, then return it"() {
        expect:
        DataImportSchemaValidator.extractTicketNumber(toJson(VALID_REQUEST + [ticketNumber: ticketNumber])) == ticketNumber

        where:
        ticketNumber << [0G, 12345G, 123456789012345678901G]
    }

    void "parseRequestEnvelope, when envelope is valid, then return the request with its fields"() {
        given:
        String json = toJson(VALID_REQUEST + [dataType: 'other', version: 99, ticketNumber: 123456789012345678901G, rows: [VALID_ROW, VALID_ROW]])

        when:
        Result<ImportRequest, List<JsonValidationError>> result = DataImportSchemaValidator.parseRequestEnvelope(json)

        then:
        result.success
        !result.failure
        ImportRequest request = result.value
        request.rawJson == json
        request.dataType == 'other'
        request.version == 99
        request.ticketNumber == 123456789012345678901G
        request.rows.size() == 2
        request.rowCount == 2
    }

    @Unroll
    void "parseRequestEnvelope, when request is '#json', then return failure with #code"() {
        when:
        Result<ImportRequest, List<JsonValidationError>> result = DataImportSchemaValidator.parseRequestEnvelope(json)

        then:
        result.failure
        result.error*.code == [code]

        where:
        json                                                                   || code
        '[1]'                                                                  || DataImportSchemaValidator.NO_OBJECT
        '{"a":'                                                                || DataImportSchemaValidator.INVALID_JSON
        null                                                                   || DataImportSchemaValidator.INVALID_JSON
        '{"dataType": "ONT", "version": 3, "ticketNumber": 1, "rows": []}'     || DataImportSchemaValidator.NOT_MATCHING_SCHEMA
        '{"dataType": "ONT", "version": 3, "ticketNumber": 1.0, "rows": [{}]}' || DataImportSchemaValidator.NO_INTEGER
    }

    void "validateImportRequest, when request matches the request schema, then return no errors"() {
        given:
        ImportRequest request = parse(toJson(VALID_REQUEST))

        expect:
        DataImportSchemaValidator.validateImportRequest(request, createVersion()) == []
    }

    void "validateImportRequest, when the data type version differs from the request, then return not matching schema"() {
        given:
        ImportRequest request = parse(toJson(VALID_REQUEST))

        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateImportRequest(request, createVersion('ONT', 4))

        then:
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location == ['#/version']
    }

    void "validateImportRequest, when a path in a row is relative, then return no absolute path at the row"() {
        given:
        ImportRequest request = parse(toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/ok'], [project: 'p', file: 'rel']]]))

        expect:
        DataImportSchemaValidator.validateImportRequest(request, createVersion('ONT', 3, SCHEMA_WITH_PATHS)) ==
                [error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/rows/1/file')]
    }

    void "extractRowValues, when request has several rows, then return the values of the target types in row and key order"() {
        given:
        ImportRequest request = parse(toJson(VALID_REQUEST + [rows: [
                [project: 'p1', file: '/a', dir: '/d', md5: null],
                [project: 'p2', dir: '/e'],
        ]]))
        Map<String, KeyType> keyTypes = DataImportSchemaValidator.extractKeyTypes(SCHEMA_WITH_PATHS)

        expect:
        DataImportSchemaValidator.extractRowValues(request, keyTypes, EnumSet.of(KeyType.FILE, KeyType.DIRECTORY)).collect { RowValue rv ->
            [rv.rowIndex, rv.key, rv.keyType, rv.value]
        } == [
                [0, 'dir', KeyType.DIRECTORY, '/d'],
                [0, 'file', KeyType.FILE, '/a'],
                [1, 'dir', KeyType.DIRECTORY, '/e'],
        ]
        DataImportSchemaValidator.extractRowValues(request, keyTypes, EnumSet.of(KeyType.PROJECT))*.value == ['p1', 'p2']
        DataImportSchemaValidator.extractRowValues(request, keyTypes, EnumSet.of(KeyType.MD5SUM)) == []
    }

    private static ImportRequest parse(String json) {
        return DataImportSchemaValidator.parseRequestEnvelope(json).value
    }

    void "validateRequest, when request has an unknown top-level field, then return NOT_MATCHING_SCHEMA naming it"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [priority: 1]), createVersion())

        then:
        errors.size() == 1
        errors[0].code == DataImportSchemaValidator.NOT_MATCHING_SCHEMA
        // NetworkNT 2.0.8 reports additional properties at the object, naming the property in the message
        errors[0].location == ROOT
        errors[0].detail.contains("'priority'")
    }

    @Unroll
    void "validateRequest, when #field does not match the data type version, then return NOT_MATCHING_SCHEMA at #location"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [(field): value]), createVersion('ONT', 3))

        then:
        errors*.code == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location == [location]

        where:
        field      | value   || location
        'dataType' | 'other' || '#/dataType'
        'version'  | 4       || '#/version'
    }

    @Unroll
    void "validateRequest, when row #name, then return NOT_MATCHING_SCHEMA at #location"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [rows: [row]]), createVersion())

        then:
        errors
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location.unique() == [location]

        where:
        name                        | row                          || location
        'is a string'               | 'row'                        || '#/rows/0'
        'is an array'               | ['p', '/a']                  || '#/rows/0'
        'misses a required key'     | [project: 'p']               || '#/rows/0'
        'has a value of wrong type' | [project: 5, file: '/a']     || '#/rows/0/project'
    }

    void "validateRequest, when several rows are invalid, then return one error per location with the row index"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: [VALID_ROW, [project: 'p'], [project: 'p', file: 5]]])

        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(request, createVersion())

        then:
        errors*.code.unique() == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location == ['#/rows/1', '#/rows/2/file']
    }

    void "validateRequest, when a row has additional keys, then return no errors"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: [VALID_ROW + [unknown: [nested: true]]]])

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion()) == []
    }

    @Unroll
    void "validateRequest, when row schema uses a local reference and #idCase, then validate rows against the referenced rule"() {
        given:
        DataTypeVersion version = createVersion('ONT', 3, withId(SCHEMA_WITH_REFERENCE, id))

        expect:
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/a']]]), version) == []
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/a'], [project: 'p', file: 'rel']]]), version)*.location ==
                ['#/rows/1/file']

        where:
        idCase                      | id
        'has no $id'                | null
        'has its own absolute $id'  | 'urn:otp:test:reference'
    }

    void "validateRequest, when two row schemas have the same absolute \$id, then each request is validated against its own row schema"() {
        given:
        String shared = 'https://otp.invalid/shared.json'
        DataTypeVersion slash = createVersion('ONT', 3, withId(SCHEMA_WITH_REFERENCE, shared))
        DataTypeVersion letter = createVersion('ONT', 4, withId(SCHEMA_WITH_REFERENCE.replace('"^/"', '"^x"'), shared))

        expect:
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/a']]]), slash) == []
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [version: 4, rows: [[project: 'p', file: '/a']]]), letter)*.location ==
                ['#/rows/0/file']
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/a']]]), slash) == []
    }

    @Unroll
    void "validateRequest, when request is '#json', then return #expected"() {
        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(json, createVersion())

        then:
        errors*.code == [expected]
        expected == DataImportSchemaValidator.NO_OBJECT ? errors[0].location == ROOT : errors[0].location ==~ TEXT_POSITION

        where:
        json               || expected
        '{"rows": ['       || DataImportSchemaValidator.INVALID_JSON
        '{"a": 1} x'       || DataImportSchemaValidator.INVALID_JSON
        '{"a": 1, "a": 2}' || DataImportSchemaValidator.INVALID_JSON
        '   '              || DataImportSchemaValidator.INVALID_JSON
        null               || DataImportSchemaValidator.INVALID_JSON
        '[1, 2]'           || DataImportSchemaValidator.NO_OBJECT
        '"text"'           || DataImportSchemaValidator.NO_OBJECT
        '5'                || DataImportSchemaValidator.NO_OBJECT
    }

    void "validateRequest, when row schema \$id is an unreachable https URL, then validate without network access"() {
        given:
        // the TLD 'invalid' never resolves (RFC 2606), so a network access would fail
        DataTypeVersion version = createVersion('ONT', 3, withId(VALID_SCHEMA, 'https://otp.invalid/row.json'))

        expect:
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST), version) == []
        DataImportSchemaValidator.validateRequest(toJson(VALID_REQUEST + [rows: [[project: 'p']]]), version)*.location == ['#/rows/0']
    }

    void "validateRequest, when called repeatedly, then the result stays the same"() {
        given:
        DataTypeVersion version = createVersion()
        String request = toJson(VALID_REQUEST + [version: 4, rows: [[project: 'p']]])

        when:
        List<JsonValidationError> first = DataImportSchemaValidator.validateRequest(request, version)

        then:
        first
        DataImportSchemaValidator.validateRequest(request, version) == first
        DataImportSchemaValidator.buildRequestSchema(version) == DataImportSchemaValidator.buildRequestSchema(version)
    }

    @Unroll
    void "validateRequest, when #keyType value is '#value', then return #code at the row"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/ok'], [project: 'p', (key): value]]])

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion('ONT', 3, SCHEMA_WITH_PATHS)) == [error(code, "#/rows/1/${key}")]

        where:
        keyType             | key    | value                              || code
        KeyType.FILE        | 'file' | 'relative/file.txt'                || DataImportSchemaValidator.NO_ABSOLUTE_PATH
        KeyType.FILE        | 'file' | '/path/../file.txt'                || DataImportSchemaValidator.NO_ABSOLUTE_PATH
        KeyType.DIRECTORY   | 'dir'  | '/path/./dir'                      || DataImportSchemaValidator.NO_ABSOLUTE_PATH
        KeyType.MD5SUM      | 'md5'  | '0123456789ABCDEF0123456789ABCDEF' || DataImportSchemaValidator.INVALID_MD5SUM
        KeyType.MD5SUM      | 'md5'  | '0123456789abcdef'                 || DataImportSchemaValidator.INVALID_MD5SUM
    }

    /** row schema without type for the project, so that the schema alone does not restrict its value */
    static final String SCHEMA_WITH_UNTYPED_PROJECT = '''
        {
          "type": "object",
          "properties": {
            "project": { "otpKeyType": "PROJECT" },
            "file":    { "type": "string", "otpKeyType": "FILE" }
          },
          "required": ["project"]
        }
        '''

    @Unroll
    void "validateRequest, when the project is #value, then return invalid project at the row"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: [[project: 'p', file: '/ok'], [project: value, file: '/ok']]])

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion('ONT', 3, SCHEMA_WITH_UNTYPED_PROJECT)) ==
                [error(DataImportSchemaValidator.INVALID_PROJECT, '#/rows/1/project')]

        where:
        value << [null, 5, true, ['p']]
    }

    void "validateRowValues, when the project is not text, then return invalid project"() {
        given:
        Map<String, KeyType> keyTypes = DataImportSchemaValidator.extractKeyTypes(SCHEMA_WITH_UNTYPED_PROJECT)

        expect:
        DataImportSchemaValidator.validateRowValues('{"project": null, "file": "/ok"}', keyTypes) ==
                [error(DataImportSchemaValidator.INVALID_PROJECT, '#/project')]
        DataImportSchemaValidator.validateRowValues('{"project": "p", "file": "/ok"}', keyTypes) == []
    }

    void "validateRequest, when paths and md5sums are invalid in several rows, then return one error per row and key"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: [
                [project: 'p', file: 'relative'],
                [project: 'p', file: '/ok', dir: '/ok', md5: '0123456789abcdef0123456789abcdef'],
                [project: 'p', file: 'relative', md5: 'x'],
        ]])

        expect:
        DataImportSchemaValidator.validateRequest(request, createVersion('ONT', 3, SCHEMA_WITH_PATHS)) == [
                error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/rows/0/file'),
                error(DataImportSchemaValidator.NO_ABSOLUTE_PATH, '#/rows/2/file'),
                error(DataImportSchemaValidator.INVALID_MD5SUM, '#/rows/2/md5'),
        ]
    }

    void "validateRequest, when request has schema errors and invalid paths, then return only the schema errors"() {
        given:
        String request = toJson(VALID_REQUEST + [version: 4, rows: [[project: 'p', file: 'relative']]])

        when:
        List<JsonValidationError> errors = DataImportSchemaValidator.validateRequest(request, createVersion('ONT', 3, SCHEMA_WITH_PATHS))

        then:
        errors*.code == [DataImportSchemaValidator.NOT_MATCHING_SCHEMA]
        errors*.location == ['#/version']
    }

    void "extractRows returns each row as a JSON object in the order of the request"() {
        given:
        String request = toJson(VALID_REQUEST + [rows: [
                [project: 'p', file: '/first'],
                [project: 'q', file: '/second'],
        ]])

        when:
        List<JsonNode> rows = DataImportSchemaValidator.extractRows(request)

        then:
        rows.every { JsonNode row -> row.isObject() }
        rows*.toString() == [
                '{"project":"p","file":"/first"}',
                '{"project":"q","file":"/second"}',
        ]
    }

    private static JsonValidationError error(String code, String location, String detail = null) {
        return new JsonValidationError(code, location, detail)
    }

    private static String toJson(Map<String, Object> request) {
        return JsonOutput.toJson(request)
    }

    private static String withId(String schema, String id) {
        // the schema starts with "{"
        return id ? '{"$id": "' + id + '", ' + schema.trim().substring(1) : schema
    }
}
