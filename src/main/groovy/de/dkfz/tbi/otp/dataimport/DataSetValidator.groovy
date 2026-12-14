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

/**
 * Rules for the data of a {@link DataSet}, used by its constraints.
 */
class DataSetValidator {

    /**
     * Checks the data against the row schema, verifying that the values of the keys of type FILE and DIRECTORY are absolute paths
     * without the path components "." and "..", and that the values of the keys of type MD5SUM are valid md5sums.
     * If the data type version or its schema are missing or invalid, only the check for a JSON object will be done.
     *
     * @return the validation errors, or an empty list if the data is valid
     */
    static List<JsonValidationError> validateRawJsonData(String rawJsonData, DataTypeVersion dataTypeVersion) {
        if (!dataTypeVersion || !DataImportSchemaValidator.isValidRowSchema(dataTypeVersion.rawJsonSchema)) {
            return DataImportSchemaValidator.validateJsonObject(rawJsonData)
        }
        return DataImportSchemaValidator.validateRow(rawJsonData, dataTypeVersion.rawJsonSchema)
    }
}
