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
import grails.gorm.transactions.Transactional

@Transactional(readOnly = true)
class DataSetService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()

    /**
     * @return one entry for each key of type FILE or DIRECTORY with a value in the data set, sorted by key name.
     * The FILE entry contains the value of the MD5SUM key, if the data set has one.
     */
    List<DataSetEntryDto> getEntries(final DataSet dataSet) {
        JsonNode json = OBJECT_MAPPER.readTree(dataSet.rawJsonData)
        Set<Key> keys = dataSet.dataTypeVersion.keys
        Key md5sumKey = keys.find { Key key -> key.keyType == KeyType.MD5SUM }
        String md5sum = md5sumKey ? json.get(md5sumKey.name)?.textValue() : null

        return keys.findResults { Key key ->
            if (key.keyType != KeyType.FILE && key.keyType != KeyType.DIRECTORY) {
                return null
            }
            String source = json.get(key.name)?.textValue()
            return source == null ? null : new DataSetEntryDto(
                    keyName: key.name,
                    keyType: key.keyType,
                    source: source,
                    md5sum: key.keyType == KeyType.FILE ? md5sum : null,
            )
        }.sort { DataSetEntryDto entry -> entry.keyName }
    }
}
