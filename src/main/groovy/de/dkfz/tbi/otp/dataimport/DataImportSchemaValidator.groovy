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

import com.fasterxml.jackson.core.JacksonException
import com.fasterxml.jackson.core.JsonLocation
import com.fasterxml.jackson.core.JsonPointer
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.networknt.schema.Error as SchemaError
import com.networknt.schema.Schema
import com.networknt.schema.SchemaException
import com.networknt.schema.SchemaLocation
import com.networknt.schema.SchemaRegistry
import com.networknt.schema.dialect.BasicDialectRegistry
import com.networknt.schema.dialect.Dialect
import com.networknt.schema.dialect.Dialects
import com.networknt.schema.keyword.NonValidationKeyword
import com.networknt.schema.path.NodePath
import groovy.transform.TupleConstructor

import de.dkfz.tbi.otp.utils.Result
import de.dkfz.tbi.otp.utils.StringUtils
import de.dkfz.tbi.otp.utils.validation.OtpPathValidator

import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

/**
 * Validates the JSON schema of one row of a data import ({@link DataTypeVersion#rawJsonSchema}) and checks the rows against it.
 *
 * The validation works without network access: the meta-schema of draft 2020-12 is shipped with the library,
 * and remote resources are never fetched, so a schema referencing a remote resource is invalid.
 *
 * The validation methods return the {@link JsonValidationError}s found, of which several can have the same location, or an empty list
 * for a valid value. The location is a JSON pointer with the prefix {@code #}, e.g. {@code #/properties/project}, or for an invalid JSON
 * the position in the text, e.g. {@code line 2, column 5}.
 *
 * Valid row schemas (compiled and with their key types) are cached, since each row of an import is validated against the same schema,
 * so that a row schema is parsed only once. The number of row schemas is small (one per {@link DataTypeVersion}), so the cache is not limited.
 */
class DataImportSchemaValidator {

    /** keyword in each property of the row schema defining the {@link KeyType} of the key */
    static final String KEY_TYPE_KEYWORD = "otpKeyType"

    static final String CODE_PREFIX = "json.validate."
    static final String INVALID_JSON = "${CODE_PREFIX}invalid.json"
    static final String INVALID_SCHEMA = "${CODE_PREFIX}invalid.schema"
    static final String NO_OBJECT_SCHEMA = "${CODE_PREFIX}no.object.schema"
    static final String NO_PROPERTIES = "${CODE_PREFIX}no.properties"
    static final String INVALID_KEY_TYPE = "${CODE_PREFIX}invalid.key.type"
    static final String PROJECT_NOT_REQUIRED = "${CODE_PREFIX}project.not.required"
    static final String NO_OBJECT = "${CODE_PREFIX}no.object"
    static final String NOT_MATCHING_SCHEMA = "${CODE_PREFIX}not.matching.schema"
    static final String RELATIVE_ID = "${CODE_PREFIX}relative.id"
    static final String NO_ABSOLUTE_PATH = "${CODE_PREFIX}no.absolute.path"
    static final String INVALID_MD5SUM = "${CODE_PREFIX}invalid.md5sum"
    static final String NO_INTEGER = "${CODE_PREFIX}no.integer"
    static final String INVALID_PROJECT = "${CODE_PREFIX}invalid.project"

    /** fields of the import request envelope */
    static final String DATA_TYPE = "dataType"
    static final String VERSION = "version"
    static final String TICKET_NUMBER = "ticketNumber"
    static final String ROWS = "rows"

    /** location of the root of a JSON value */
    static final String ROOT = "#"

    /**
     * The envelope of an import request, the schema of everything but the rows, which are defined by the row schema of a
     * {@link DataTypeVersion} (see {@link #buildRequestSchema}); here, the rows are not restricted ({@code "items": {}}).
     * The values of {@code dataType} and {@code version} are fixed by the {@link DataTypeVersion} as well.
     */
    static final String REQUEST_ENVELOPE = '''
        {
          "$schema": "https://json-schema.org/draft/2020-12/schema",
          "type": "object",
          "properties": {
            "dataType":     { "type": "string" },
            "version":      { "type": "integer" },
            "ticketNumber": { "type": "integer", "minimum": 0 },
            "rows":         { "type": "array", "minItems": 1, "items": {} }
          },
          "required": ["dataType", "version", "ticketNumber", "rows"],
          "additionalProperties": false
        }
        '''

    private static final String META_SCHEMA = "https://json-schema.org/draft/2020-12/schema"
    private static final String SCHEMA_ID = '$id'
    private static final String ID_PREFIX = "urn:otp:data-type:"
    private static final String PROPERTIES = "properties"
    private static final String REQUIRED = "required"
    private static final Pattern MD5SUM_PATTERN = ~/^[0-9a-f]{32}$/

    /**
     * Fails on content after the JSON value, e.g. {@code {"a": 1} x}, and on duplicate keys, e.g. {@code {"a": 1, "a": 2}},
     * which Jackson both accepts by default. With duplicate keys, Jackson keeps only the last value, so a check of the parsed
     * value, e.g. for an absolute path, would not see the other values of the stored JSON.
     */
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(
            DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
            DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY,
    )

    private static final Dialect DIALECT = Dialect.builder(Dialects.draft202012)
            .keyword(new NonValidationKeyword(KEY_TYPE_KEYWORD))
            .build()

    private static final SchemaRegistry REGISTRY = SchemaRegistry.builder()
            .defaultDialectId(DIALECT.id)
            .dialectRegistry(new BasicDialectRegistry(DIALECT))
            .build()

    private static final Schema META_SCHEMA_VALIDATOR = REGISTRY.getSchema(SchemaLocation.of(META_SCHEMA))

    private static final Schema REQUEST_ENVELOPE_SCHEMA = REGISTRY.getSchema(MAPPER.readTree(REQUEST_ENVELOPE))

    /** valid row schemas by their JSON */
    private static final Map<String, RowSchema> VALID_ROW_SCHEMAS = new ConcurrentHashMap<>()

    /** compiled request schemas of data type versions with a valid row schema, grouped by row schema, data type name, and version */
    private static final Map<String, Schema> REQUEST_SCHEMAS = new ConcurrentHashMap<>()

    /**
     * Checks that the row schema is a valid JSON schema (draft 2020-12) of an object with properties,
     * each having a valid {@link #KEY_TYPE_KEYWORD}. Properties of {@link KeyType#PROJECT} have to be listed in
     * {@code required}, since each row has to reference its project. An {@code $id} of the schema has to be an absolute URI, since the
     * schema is embedded into the schema of the import request ({@link #buildRequestSchema}).
     */
    static List<JsonValidationError> validateRowSchema(String schema) {
        if (schema == null) {
            return [noContent()]
        }
        if (VALID_ROW_SCHEMAS.containsKey(schema)) {
            return []
        }
        List<JsonValidationError> errors = []
        JsonNode node = parse(schema, errors)
        if (node == null) {
            return errors
        }
        errors = convert(INVALID_SCHEMA, META_SCHEMA_VALIDATOR.validate(node))
        if (errors) {
            return errors
        }
        JsonNode id = node.path(SCHEMA_ID)
        if (id.isTextual() && !isAbsoluteUri(id.asText())) {
            return [new JsonValidationError(RELATIVE_ID, location(SCHEMA_ID), id.asText())]
        }
        Schema compiledSchema
        try {
            // fails for a dialect other than draft 2020-12, e.g. "$schema" of draft 7, which passes the meta-schema check
            compiledSchema = REGISTRY.getSchema(node)
            compiledSchema.initializeValidators()
        } catch (SchemaException e) {
            String location = pointerLocation(e.error?.instanceLocation)
            return [new JsonValidationError(INVALID_SCHEMA, location, e.message)]
        }
        if (node.path("type").asText() != "object") {
            return [new JsonValidationError(NO_OBJECT_SCHEMA, ROOT, null)]
        }
        JsonNode properties = node.path(PROPERTIES)
        if (!properties.isObject() || properties.isEmpty()) {
            return [new JsonValidationError(NO_PROPERTIES, location(PROPERTIES), null)]
        }
        errors = validateKeyTypes(node)
        if (errors) {
            return errors
        }
        VALID_ROW_SCHEMAS.put(schema, new RowSchema(compiledSchema, keyTypesOf(node)))
        return []
    }

    /**
     * Builds the JSON schema (draft 2020-12) of an import request for the data type version: the {@link #REQUEST_ENVELOPE} with
     * {@code dataType} and {@code version} fixed to the values of the data type version, and a copy of its row schema as the schema of
     * each row.
     *
     * A copy without {@code $id} gets the absolute {@code $id} {@code urn:otp:data-type:<name>:<version>}, so that its references like
     * {@code #/$defs/path} still point into the row schema, and not into the envelope. An absolute {@code $id} of the row schema is kept.
     * The data type has to have a name and the row schema has to be valid ({@link #validateRowSchema}); it is not modified.
     *
     * @return a new JSON schema, not yet compiled
     */
    static JsonNode buildRequestSchema(DataTypeVersion dataTypeVersion) {
        ObjectNode schema = (ObjectNode) MAPPER.readTree(REQUEST_ENVELOPE)
        schema.withObject("/properties/dataType").put("const", dataTypeVersion.dataType.name)
        schema.withObject("/properties/version").put("const", dataTypeVersion.dataTypeVersion)
        ObjectNode rowSchema = (ObjectNode) MAPPER.readTree(dataTypeVersion.rawJsonSchema)
        if (!rowSchema.has(SCHEMA_ID)) {
            String name = StringUtils.encodeForUrl(dataTypeVersion.dataType.name).replace("+", "%20")
            rowSchema.put(SCHEMA_ID, "${ID_PREFIX}${name}:${dataTypeVersion.dataTypeVersion}".toString())
        }
        schema.withObject("/properties/rows").set("items", rowSchema)
        return schema
    }

    /**
     * Checks that the import request is a JSON object matching the request schema of the data type version
     * ({@link #buildRequestSchema}). The data type has to have a name and the row schema has to be valid ({@link #validateRowSchema}).
     * If the request matches the schema, the ticket number is checked to be written as an integer, since a JSON schema also accepts
     * e.g. 5.0 or 1e2 as integer, the values of the keys of type FILE and DIRECTORY in each row are checked to be absolute paths
     * and the values of the keys of type MD5SUM to be valid md5sums, as for a {@link DataSet} ({@link #validateRowValues}).
     * The errors in the rows have the row index in their location, e.g. {@code #/rows/1/file}.
     *
     * @return the validation errors, or an empty list if the request is valid
     * @throws SchemaException if the request schema can not be compiled, since the row schema is invalid
     */
    static List<JsonValidationError> validateRequest(String request, DataTypeVersion dataTypeVersion) {
        return checkObject(request) { JsonNode node ->
            convert(NOT_MATCHING_SCHEMA, compileRequestSchema(dataTypeVersion).validate(node)) ?:
                    validateTicketNumberNotation(node) + validateRows(node, extractKeyTypes(dataTypeVersion.rawJsonSchema))
        }
    }

    /**
     * Same as {@link #validateRequest(String, DataTypeVersion)} for a request whose envelope is already checked
     * ({@link #parseRequestEnvelope}), so that the request is not parsed and its ticket number is not checked again.
     */
    static List<JsonValidationError> validateImportRequest(ImportRequest request, DataTypeVersion dataTypeVersion) {
        return convert(NOT_MATCHING_SCHEMA, compileRequestSchema(dataTypeVersion).validate(request.root)) ?:
                validateRows(request.root, extractKeyTypes(dataTypeVersion.rawJsonSchema))
    }

    /**
     * Parses the import request once and checks that it is a JSON object matching the {@link #REQUEST_ENVELOPE} and that its ticket number
     * is written as an integer. The rows are only checked to be a non-empty array, and the values of {@code dataType} and {@code version} are not
     * compared to a data type version ({@link #validateImportRequest}); the envelope alone is checked for import requests whose data type
     * version has no valid row schema ({@link #validateRequest}).
     *
     * @return the {@link ImportRequest}, or the validation errors
     */
    static Result<ImportRequest, List<JsonValidationError>> parseRequestEnvelope(String request) {
        List<JsonValidationError> errors = []
        JsonNode node = parseObject(request, errors)
        if (node == null) {
            return Result.failure(errors)
        }
        errors = convert(NOT_MATCHING_SCHEMA, REQUEST_ENVELOPE_SCHEMA.validate(node)) ?: validateTicketNumberNotation(node)
        if (errors) {
            return Result.failure(errors)
        }
        return Result.success(new ImportRequest(
                request,
                node,
                node.get(DATA_TYPE).asText(),
                node.get(VERSION).intValue(),
                node.get(TICKET_NUMBER).bigIntegerValue(),
                node.get(ROWS),
        ))
    }

    /**
     * Checks that the ticket number is written as an integer, since a JSON schema also accepts e.g. 5.0 or 1e2 as integer.
     */
    private static List<JsonValidationError> validateTicketNumberNotation(JsonNode request) {
        return request.get(TICKET_NUMBER).isIntegralNumber() ? [] : [new JsonValidationError(NO_INTEGER, location(TICKET_NUMBER), null)]
    }

    private static List<JsonValidationError> validateRows(JsonNode request, Map<String, KeyType> keyTypes) {
        List<JsonValidationError> errors = []
        request.get(ROWS).eachWithIndex { JsonNode row, int index ->
            errors.addAll(findInvalidValues(row, keyTypes, [ROWS, index.toString()]))
        }
        return errors
    }

    /**
     * Returns the ticket number of an import request, which has to be valid ({@link #validateRequest}).
     */
    static BigInteger extractTicketNumber(String request) {
        return MAPPER.readTree(request).get(TICKET_NUMBER).bigIntegerValue()
    }

    /**
     * Returns each row of an import request whose envelope is valid ({@link #parseRequestEnvelope}) as a list of JSON objects, in the order of the request.
     */
    static List<JsonNode> extractRows(String request) {
        return MAPPER.readTree(request).get(ROWS).collect() as List<JsonNode>
    }

    /**
     * Extracts all non-null textual values in the rows of the import request whose key has one of the given {@link KeyType}s,
     * in row order and, within a row, in alphabetical order of the keys.
     */
    static List<RowValue> extractRowValues(
            ImportRequest request,
            Map<String, KeyType> keyTypes,
            Set<KeyType> targetTypes
    ) {
        List<RowValue> values = []
        List<String> matchingKeys = keyTypes.findAll { String key, KeyType type -> type in targetTypes }.keySet().sort()
        request.rows.eachWithIndex { JsonNode row, int index ->
            matchingKeys.each { String key ->
                JsonNode node = row.path(key)
                if (!node.isMissingNode() && !node.isNull() && node.isTextual()) {
                    values << new RowValue(index, key, keyTypes[key], node.asText())
                }
            }
        }
        return values
    }

    /**
     * Checks that the values in the row are valid for the {@link KeyType} of their key, as far as a JSON schema can not check it:
     * FILE and DIRECTORY have to be absolute paths without path components like {@code .} or {@code ..}
     * ({@link OtpPathValidator#isValidAbsolutePath}) and MD5SUM a valid md5sum (32 lowercase hexadecimal characters).
     * Keys missing in the row or with the value null are ignored, except for a project, which has to be text, since each row needs one.
     * The row has to be a JSON object.
     *
     * @return one error for each invalid value, sorted by key
     */
    static List<JsonValidationError> validateRowValues(String row, Map<String, KeyType> keyTypes) {
        return findInvalidValues(MAPPER.readTree(row), keyTypes, [])
    }

    /**
     * @param parentLocation the property names leading to the row, empty if the row is the root
     */
    private static List<JsonValidationError> findInvalidValues(JsonNode row, Map<String, KeyType> keyTypes, List<String> parentLocation) {
        Map<String, String> codes = new TreeMap<>()
        keyTypes.each { String key, KeyType keyType ->
            JsonNode value = row.path(key)
            // a project is needed in each row, so a null as project is invalid, too
            boolean ignored = value.isMissingNode() || (value.isNull() && keyType != KeyType.PROJECT)
            String code = ignored ? null : findValueError(value, keyType)
            if (code) {
                codes[key] = code
            }
        }
        return codes.collect { String key, String code ->
            new JsonValidationError(code, location((parentLocation + key) as String[]), null)
        }
    }

    /**
     * @return the code of the error, or null if the value is valid for the key type
     */
    private static String findValueError(JsonNode value, KeyType keyType) {
        switch (keyType) {
            case KeyType.PROJECT:
                return value.isTextual() ? null : INVALID_PROJECT
            case KeyType.FILE:
            case KeyType.DIRECTORY:
                return isAbsolutePath(value) ? null : NO_ABSOLUTE_PATH
            case KeyType.MD5SUM:
                return isMd5sum(value) ? null : INVALID_MD5SUM
            default:
                return null
        }
    }

    private static boolean isAbsolutePath(JsonNode value) {
        return value.isTextual() && OtpPathValidator.isValidAbsolutePath(value.asText())
    }

    private static boolean isMd5sum(JsonNode value) {
        return value.isTextual() && value.asText() ==~ MD5SUM_PATTERN
    }

    /**
     * @return the compiled request schema, cached if the row schema is valid, so that the cache contains only valid schemas
     */
    private static Schema compileRequestSchema(DataTypeVersion dataTypeVersion) {
        String key = MAPPER.writeValueAsString([dataTypeVersion.rawJsonSchema, dataTypeVersion.dataType.name, dataTypeVersion.dataTypeVersion])
        Schema schema = REQUEST_SCHEMAS[key]
        if (schema == null) {
            schema = REGISTRY.getSchema(buildRequestSchema(dataTypeVersion))
            schema.initializeValidators()
            if (isValidRowSchema(dataTypeVersion.rawJsonSchema)) {
                REQUEST_SCHEMAS.put(key, schema)
            }
        }
        return schema
    }

    private static boolean isAbsoluteUri(String uri) {
        try {
            return new URI(uri).isAbsolute()
        } catch (URISyntaxException ignored) {
            return false
        }
    }

    /**
     * @return whether the row schema is valid, see {@link #validateRowSchema}
     */
    static boolean isValidRowSchema(String schema) {
        return validateRowSchema(schema).isEmpty()
    }

    /**
     * Checks that the value is a JSON object.
     */
    static List<JsonValidationError> validateJsonObject(String json) {
        return checkObject(json) { [] }
    }

    /**
     * Checks that the row is a JSON object matching the row schema, which has to be valid ({@link #validateRowSchema}), and, if it
     * matches, that its values are valid for their key types ({@link #validateRowValues}).
     * The row and the row schema are each parsed once; a row schema validated before is taken from the cache.
     */
    static List<JsonValidationError> validateRow(String row, String rowSchema) {
        return checkObject(row) { JsonNode node ->
            RowSchema schema = getRowSchema(rowSchema)
            convert(NOT_MATCHING_SCHEMA, schema.compiledSchema.validate(node)) ?: findInvalidValues(node, schema.keyTypes, [])
        }
    }

    /**
     * Returns the {@link KeyType} of each property of a row schema, which has to be valid ({@link #validateRowSchema}).
     */
    static Map<String, KeyType> extractKeyTypes(String schema) {
        return VALID_ROW_SCHEMAS[schema]?.keyTypes ?: keyTypesOf(MAPPER.readTree(schema))
    }

    private static Map<String, KeyType> keyTypesOf(JsonNode schema) {
        return schema.path(PROPERTIES).properties().collectEntries { Map.Entry<String, JsonNode> property ->
            [(property.key): KeyType.valueOf(property.value.path(KEY_TYPE_KEYWORD).asText())]
        } as Map<String, KeyType>
    }

    /**
     * @return the cached row schema, or, if it was not validated before, the parsed and compiled row schema without caching it,
     * since only {@link #validateRowSchema} fills the cache, so that it contains only valid schemas
     */
    private static RowSchema getRowSchema(String rowSchema) {
        RowSchema cached = VALID_ROW_SCHEMAS[rowSchema]
        if (cached) {
            return cached
        }
        JsonNode node = MAPPER.readTree(rowSchema)
        return new RowSchema(REGISTRY.getSchema(node), keyTypesOf(node))
    }

    /**
     * @return the location of the value reached by the given property names from the root, e.g. {@code #/properties/project}
     */
    static String location(String... propertyNames) {
        JsonPointer pointer = propertyNames.inject(JsonPointer.empty()) { JsonPointer p, String name -> p.appendProperty(name) }
        return ROOT + pointer
    }

    /**
     * Checks the {@link #KEY_TYPE_KEYWORD} of each property and that the properties of {@link KeyType#PROJECT} are required.
     */
    private static List<JsonValidationError> validateKeyTypes(JsonNode schema) {
        List<String> keyTypes = KeyType.values()*.name()
        // validateRowSchema checks the schema against the meta-schema first, so "required" is either missing or a list of strings
        List<String> required = schema.path(REQUIRED).toList()*.asText()
        return schema.path(PROPERTIES).properties().collect { Map.Entry<String, JsonNode> property ->
            String keyType = property.value.path(KEY_TYPE_KEYWORD).asText()
            if (!(keyType in keyTypes)) {
                return new JsonValidationError(INVALID_KEY_TYPE, location(PROPERTIES, property.key, KEY_TYPE_KEYWORD), keyTypes.join(", "))
            }
            if (keyType == KeyType.PROJECT.name() && !(property.key in required)) {
                return new JsonValidationError(PROJECT_NOT_REQUIRED, location(PROPERTIES, property.key), null)
            }
            return null
        }.findAll()
    }

    /**
     * @return one error for each location and message; the meta-schema validation reports some errors more than once.
     * The duplicates are removed through a set, since unique() compares each pair of errors, of which a request can have many.
     */
    private static List<JsonValidationError> convert(String code, List<SchemaError> schemaErrors) {
        Set<JsonValidationError> errors = new LinkedHashSet<>()
        schemaErrors.each { SchemaError error ->
            errors << new JsonValidationError(code, pointerLocation(error.instanceLocation), error.message)
        }
        return errors.toList()
    }

    /**
     * @return the location of the path, or the root if the path is unknown, e.g. for an exception without location
     */
    private static String pointerLocation(NodePath path) {
        return path == null ? ROOT : ROOT + path
    }

    private static String textLocation(JsonLocation location) {
        return location ? "line ${location.lineNr}, column ${location.columnNr}" : ROOT
    }

    private static JsonValidationError noContent() {
        return new JsonValidationError(INVALID_JSON, "line 1, column 1", "no content")
    }

    /**
     * The check is a closure, so that the validation methods do not have to handle a failed parsing each on their own.
     *
     * @return the errors found by the check of the parsed JSON object, or, without calling the check, the error of a value which is
     * not a valid JSON or not an object
     */
    private static List<JsonValidationError> checkObject(String json, Closure<List<JsonValidationError>> check) {
        List<JsonValidationError> parseErrors = []
        JsonNode node = parseObject(json, parseErrors)
        return node == null ? parseErrors : check(node)
    }

    /**
     * @return the parsed JSON object, or null if it is not a valid JSON or not an object; then the error is added to the given list
     */
    private static JsonNode parseObject(String json, List<JsonValidationError> errors) {
        JsonNode node = parse(json, errors)
        if (node != null && !node.isObject()) {
            errors << new JsonValidationError(NO_OBJECT, ROOT, null)
            return null
        }
        return node
    }

    /**
     * @return the parsed JSON, or null if it is not a valid JSON, including an empty or blank input; then the error is added to the given list
     */
    private static JsonNode parse(String json, List<JsonValidationError> errors) {
        if (json == null) {
            errors << noContent()
            return null
        }
        JsonNode node = null
        try {
            node = MAPPER.readTree(json)
            // for blank input, Jackson returns a MissingNode instead of failing
            if (node.isMissingNode()) {
                errors << noContent()
                node = null
            }
        } catch (JacksonException e) {
            errors << new JsonValidationError(INVALID_JSON, textLocation(e.location), e.originalMessage)
        }
        return node
    }

    /**
     * A valid row schema, compiled and with the {@link KeyType} of each property.
     */
    @TupleConstructor
    private static class RowSchema {
        final Schema compiledSchema
        final Map<String, KeyType> keyTypes
    }
}
