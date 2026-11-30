// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only

package xyz.gortex.gmcplugins.core.data.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class SqlScriptsTest {
    @Test
    void splitsOnSemicolonsOutsideQuotesAndComments() {
        String sql = "CREATE TABLE a (v TEXT DEFAULT 'x;y');\n"
                + "-- comment; still comment\n"
                + "INSERT INTO a VALUES (\"q;\");\n"
                + "/* block; comment */ INSERT INTO a VALUES (`b;`);\n"
                + "INSERT INTO a VALUES ('it''s;');;\n"
                + "-- only a comment;\n";
        assertEquals(Arrays.asList(
                "CREATE TABLE a (v TEXT DEFAULT 'x;y')",
                "-- comment; still comment\nINSERT INTO a VALUES (\"q;\")",
                "/* block; comment */ INSERT INTO a VALUES (`b;`)",
                "INSERT INTO a VALUES ('it''s;')"),
                SqlScripts.split(sql, false));
    }

    @Test
    void keepsDollarQuotedBodiesAndPlaceholders() {
        String sql = "CREATE FUNCTION f() RETURNS int AS $body$ SELECT 1; $body$ LANGUAGE sql;"
                + "DO $$ BEGIN PERFORM 1; END $$;"
                + "SELECT $1";
        assertEquals(Arrays.asList(
                "CREATE FUNCTION f() RETURNS int AS $body$ SELECT 1; $body$ LANGUAGE sql",
                "DO $$ BEGIN PERFORM 1; END $$",
                "SELECT $1"), SqlScripts.split(sql, false));
        assertEquals(Arrays.asList("SELECT $a b"), SqlScripts.split("SELECT $a b", false));
    }

    @Test
    void backslashEscapesOnlyWhenRequested() {
        String sql = "INSERT INTO a VALUES ('x\\'; y'); SELECT 2";
        assertEquals(Arrays.asList("INSERT INTO a VALUES ('x\\'; y')", "SELECT 2"),
                SqlScripts.split(sql, true));
        assertEquals(Arrays.asList("INSERT INTO a VALUES ('x\\'", "y'); SELECT 2"),
                SqlScripts.split(sql, false));
    }

    @Test
    void unterminatedConstructsRunToTheEnd() {
        assertEquals(Arrays.asList("SELECT 'open; x"), SqlScripts.split("SELECT 'open; x", false));
        assertEquals(Arrays.asList("SELECT 1 /* open; x"),
                SqlScripts.split("SELECT 1 /* open; x", false));
        assertEquals(Arrays.asList("SELECT $q$ open; x"),
                SqlScripts.split("SELECT $q$ open; x", false));
        assertTrue(SqlScripts.split("  ;  ; -- nothing", false).isEmpty());
        assertEquals(Arrays.asList("SELECT 1 -- tail"), SqlScripts.split("SELECT 1 -- tail", false));
    }

    @Test
    void checksumIgnoresLineEndingsOnly() {
        String lf = SqlScripts.checksum("A;\nB;\n");
        assertEquals(lf, SqlScripts.checksum("A;\r\nB;\r\n"));
        assertEquals(lf, SqlScripts.checksum("A;\rB;\r"));
        assertNotEquals(lf, SqlScripts.checksum("A;\nB; \n"));
        assertEquals(64, lf.length());
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                SqlScripts.checksum(""));
    }
}
