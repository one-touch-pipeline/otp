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

databaseChangeLog = {

    changeSet(author: "rakhshankhah", id: "otp-3139-1") {
        createTable(tableName: "data_set_import_instance") {
            column(name: "id", type: "BIGINT") {
                constraints(nullable: "false", primaryKey: "true", primaryKeyName: "data_set_import_instancePK")
            }

            column(name: "version", type: "BIGINT") {
                constraints(nullable: "false")
            }

            column(name: "date_created", type: "TIMESTAMP WITH TIME ZONE") {
                constraints(nullable: "false")
            }

            column(name: "last_updated", type: "TIMESTAMP WITH TIME ZONE") {
                constraints(nullable: "false")
            }

            column(name: "ticket_id", type: "BIGINT") {
                constraints(nullable: "false")
            }

            column(name: "priority_id", type: "BIGINT") {
                constraints(nullable: "false")
            }

            column(name: "state", type: "VARCHAR(255)") {
                constraints(nullable: "false")
            }
        }
    }

    changeSet(author: "rakhshankhah", id: "otp-3139-2") {
        createTable(tableName: "data_set_import_instance_data_set") {
            column(name: "data_set_import_instance_data_sets_id", type: "BIGINT") {
                constraints(nullable: "false")
            }

            column(name: "data_set_id", type: "BIGINT") {
                constraints(nullable: "false")
            }
        }
    }

    changeSet(author: "rakhshankhah", id: "otp-3139-3") {
        addForeignKeyConstraint(
                constraintName: "data_set_import_instance_ticket_fkey",
                baseTableName: "data_set_import_instance",
                baseColumnNames: "ticket_id",
                referencedTableName: "ticket",
                referencedColumnNames: "id"
        )
        addForeignKeyConstraint(
                constraintName: "data_set_import_instance_priority_fkey",
                baseTableName: "data_set_import_instance",
                baseColumnNames: "priority_id",
                referencedTableName: "processing_priority",
                referencedColumnNames: "id"
        )
        addForeignKeyConstraint(
                constraintName: "data_set_import_instance_data_set_instance_fkey",
                baseTableName: "data_set_import_instance_data_set",
                baseColumnNames: "data_set_import_instance_data_sets_id",
                referencedTableName: "data_set_import_instance",
                referencedColumnNames: "id"
        )
        addForeignKeyConstraint(
                constraintName: "data_set_import_instance_data_set_data_set_fkey",
                baseTableName: "data_set_import_instance_data_set",
                baseColumnNames: "data_set_id",
                referencedTableName: "data_set",
                referencedColumnNames: "id"
        )
    }

    changeSet(author: "rakhshankhah", id: "otp-3139-4") {
        createIndex(indexName: "data_set_import_instance_ticket_idx", tableName: "data_set_import_instance") {
            column(name: "ticket_id")
        }
        createIndex(indexName: "data_set_import_instance_priority_idx", tableName: "data_set_import_instance") {
            column(name: "priority_id")
        }
        createIndex(indexName: "data_set_import_instance_state_idx", tableName: "data_set_import_instance") {
            column(name: "state")
        }
        createIndex(indexName: "data_set_import_instance_data_set_instance_idx", tableName: "data_set_import_instance_data_set") {
            column(name: "data_set_import_instance_data_sets_id")
        }
        createIndex(indexName: "data_set_import_instance_data_set_data_set_idx", tableName: "data_set_import_instance_data_set") {
            column(name: "data_set_id")
        }
    }
}
